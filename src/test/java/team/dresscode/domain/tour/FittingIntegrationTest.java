package team.dresscode.domain.tour;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import team.dresscode.common.storage.ImageStorage;
import team.dresscode.domain.tour.repository.FittingCleanupRepository;
import team.dresscode.domain.tour.service.FittingFileCleanup;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "springdoc.api-docs.enabled=true")
class FittingIntegrationTest {
    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate db;
    @Autowired ImageStorage storage;
    @Autowired ObjectMapper json;
    MockMvc mvc;
    long owner;
    long other;

    @BeforeEach
    void setup() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        owner = createUser();
        other = createUser();
    }

    @AfterEach
    void cleanFixtures() {
        db.update("DELETE FROM fitting_photos WHERE user_id IN (?, ?)", owner, other);
        db.update("DELETE FROM fitting_records WHERE user_id IN (?, ?)", owner, other);
        db.update("DELETE FROM dress_designs WHERE user_id IN (?, ?)", owner, other);
        db.update("DELETE FROM users WHERE user_id IN (?, ?)", owner, other);
    }

    private long createUser() {
        var subject = UUID.randomUUID().toString();
        db.update("INSERT INTO users (auth_subject, nickname) VALUES (?, '테스트')", subject);
        return db.queryForObject("SELECT user_id FROM users WHERE auth_subject = ?", Long.class, subject);
    }

    private ResultActions create(String body) throws Exception {
        return mvc.perform(post("/me/fittings").with(user(Long.toString(owner))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void withoutBaseDesignKeepsFittingsAndExcludesAllCategories() throws Exception {
        var response = create("""
                {"shopName":"샵","rating":5,"tagIds":[11,21]}
                """).andExpect(status().isCreated()).andReturn().getResponse();
        long id = json.readTree(response.getContentAsString()).get("data").get("fittingId").asLong();
        var me = user(Long.toString(owner));
        mvc.perform(get("/me/fittings").with(me)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fittings[0].imageUrl").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.fittings[0].fittingId").value(id))
                .andExpect(jsonPath("$.data.fittings[0].matchPercent").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.fittings[0].comparedCount").value(0));
        mvc.perform(get("/fittings/{id}", id).with(me)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.matchPercent").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.comparedCount").value(0))
                .andExpect(jsonPath("$.data.comparisons.length()").value(6))
                .andExpect(jsonPath("$.data.comparisons[*].result", org.hamcrest.Matchers.everyItem(
                        org.hamcrest.Matchers.is("SKIPPED"))))
                .andExpect(jsonPath("$.data.summary").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.data.createdAt").isString())
                .andExpect(jsonPath("$.data.comparisons[0].categoryLabel").value("전체 스타일"))
                .andExpect(jsonPath("$.data.comparisons[0].tagLabel").value("A라인"))
                .andExpect(jsonPath("$.data.comparisons[0].baseTagLabel").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.comparisons[0].tagId").value(11));
    }

    @Test
    void rankingAndDetailUseLatestSuccessfulBaseAndSeparateOwners() throws Exception {
        var me = user(Long.toString(owner));
        var stranger = user(Long.toString(other));
        mvc.perform(get("/me/fittings")).andExpect(status().isUnauthorized());
        mvc.perform(get("/fittings/1")).andExpect(status().isUnauthorized());
        mvc.perform(get("/fittings/oops").with(me)).andExpect(status().isBadRequest());
        var ids = new java.util.ArrayList<Long>();
        for (String tags : List.of("[12]", "[11,21,31,41,51,62]", "[11,21,31,41,51,61]",
                "[11,21,31,41,51,62]", "[]", "[11,21,31,42,52,62]")) {
            int rating = ids.size() == 2 ? 4 : 5;
            var body = create("""
                    {"shopName":"샵","rating":%d,"tagIds":%s}
                    """.formatted(rating, tags)).andExpect(status().isCreated())
                    .andReturn().getResponse().getContentAsString();
            ids.add(json.readTree(body).get("data").get("fittingId").asLong());
        }
        long input = design(owner, "BUILDER_INPUT", "BASE");
        long result = design(owner, "GENERATED", "BASE");
        db.update("""
                INSERT INTO design_tags (design_id, category_code, tag_id) VALUES
                (?, 'SILHOUETTE', 11), (?, 'MATERIAL', 21), (?, 'NECKLINE', 31),
                (?, 'SHOULDER', 41), (?, 'WAIST', 51), (?, 'EMBELLISHMENT', 61)
                """, input, input, input, input, input, input);
        db.update("""
                INSERT INTO image_generation_jobs
                (user_id, input_design_id, result_design_id, request_key, status, finished_at)
                VALUES (?, ?, ?, 'base', 'SUCCEEDED', NOW())
                """, owner, input, result);
        for (int repeat = 0; repeat < 2; repeat++) {
            mvc.perform(get("/me/fittings").with(me)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.fittings[*].sequenceNo", org.hamcrest.Matchers.contains(2, 4, 6, 1, 5, 3)))
                    .andExpect(jsonPath("$.data.fittings[*].rank", org.hamcrest.Matchers.contains(1, 2, 3, 4, 5, 6)))
                    .andExpect(jsonPath("$.data.fittings[0].matchPercent").value(83))
                    .andExpect(jsonPath("$.data.fittings[2].matchPercent").value(50))
                    .andExpect(jsonPath("$.data.fittings[3].matchPercent").value(0))
                    .andExpect(jsonPath("$.data.fittings[4].matchPercent").value(org.hamcrest.Matchers.nullValue()))
                    .andExpect(jsonPath("$.data.fittings[5].matchPercent").value(100));
        }
        for (var example : Map.of(1, 83, 2, 100, 5, 50).entrySet()) {
            mvc.perform(get("/fittings/{id}", ids.get(example.getKey())).with(me))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.matchPercent").value(example.getValue()))
                    .andExpect(jsonPath("$.data.comparisons.length()").value(6))
                    .andExpect(jsonPath("$.data.comparisons[0].baseTagLabel").value("A라인"))
                    .andExpect(jsonPath("$.data.comparisons[0].result").value("MATCH"));
        }
        mvc.perform(get("/fittings/{id}", ids.getFirst()).with(me))
                .andExpect(jsonPath("$.data.comparisons[0].result").value("DIFF"))
                .andExpect(jsonPath("$.data.comparisons[1].result").value("SKIPPED"));
        mvc.perform(get("/me/fittings").with(stranger)).andExpect(jsonPath("$.data.fittings").isEmpty());
        mvc.perform(get("/fittings/{id}", ids.getFirst()).with(stranger))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TOUR404"));

        long id = ids.getFirst();
        edit(id, """
                {"shopName":" 수정 ","tagIds":[11,22]}
                """).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.shopName").value("수정"))
                .andExpect(jsonPath("$.data.matchPercent").value(50))
                .andExpect(jsonPath("$.data.matchedCount").value(1))
                .andExpect(jsonPath("$.data.comparedCount").value(2));
        edit(id, "{\"rating\":5}").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.matchPercent").value(50));
        edit(id, "{\"tagIds\":[]}").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.matchPercent").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.comparedCount").value(0));
    }

    @Test
    void firstPhotoIsAnOwnerOnlyFallbackWhenThereIsNoReferenceImage() throws Exception {
        byte[] bytes = {1, 2, 3};
        String key = storage.save("fittings", "png", bytes);
        try {
            long id = photo(owner);
            db.update("UPDATE fitting_photos SET storage_key = ? WHERE media_id = ?", key, id);
            var me = user(Long.toString(owner));
            String path = "/files/fittings/" + id;
            // 업로드 직후 미리보기를 위해 연결 전에도 본인은 볼 수 있다.
            mvc.perform(get(path).with(me)).andExpect(status().isOk()).andExpect(content().bytes(bytes));
            mvc.perform(get(path).with(user(Long.toString(other)))).andExpect(status().isNotFound());
            var response = create("""
                    {"shopName":"샵","rating":5,"photoMediaIds":[%d,%d]}
                    """.formatted(id, photo(owner))).andExpect(status().isCreated()).andReturn().getResponse();
            long fittingId = json.readTree(response.getContentAsString()).get("data").get("fittingId").asLong();
            mvc.perform(get("/me/fittings").with(me))
                    .andExpect(jsonPath("$.data.fittings[0].imageUrl", org.hamcrest.Matchers.endsWith(path)));
            mvc.perform(get("/fittings/{id}", fittingId).with(me))
                    .andExpect(jsonPath("$.data.photos[0].url", org.hamcrest.Matchers.endsWith(path)))
                    .andExpect(jsonPath("$.data.photos[0].mediaId").value(id));
            mvc.perform(get(path).with(me)).andExpect(status().isOk())
                    .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                    .andExpect(content().contentType(MediaType.IMAGE_PNG)).andExpect(content().bytes(bytes));
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
            mvc.perform(get(path).with(user(Long.toString(other)))).andExpect(status().isNotFound());
            mvc.perform(get("/files/" + key).with(user(Long.toString(other))))
                    .andExpect(status().is4xxClientError());
        } finally {
            storage.delete(key);
        }
    }

    private long photo(long user) {
        var key = UUID.randomUUID().toString();
        db.update("INSERT INTO fitting_photos (user_id, storage_key, mime_type, byte_size) VALUES (?, ?, 'image/png', 256)",
                user, key);
        return db.queryForObject("SELECT media_id FROM fitting_photos WHERE storage_key = ?", Long.class, key);
    }

    private long design(long user, String kind, String usage) {
        var marker = UUID.randomUUID().toString();
        db.update("""
                INSERT INTO dress_designs (user_id, kind, usage_type, free_text)
                VALUES (?, ?, ?, ?)
                """, user, kind, usage, marker);
        return db.queryForObject("SELECT design_id FROM dress_designs WHERE user_id = ? AND free_text = ?",
                Long.class, user, marker);
    }

    @Test
    void authenticatedPostAndOpenApiAgree() throws Exception {
        create("""
                {"shopName":" 메종 아린 ","rating":4}
                """).andExpect(status().isCreated())
            .andExpect(jsonPath("$.code").value("COMMON201"))
            .andExpect(jsonPath("$.data.fittingId").isNumber())
            .andExpect(jsonPath("$.data.sequenceNo").value(1))
            .andExpect(jsonPath("$.data.name").value("1번 드레스"))
            .andExpect(jsonPath("$.data.shopName").value("메종 아린"))
            .andExpect(jsonPath("$.data.rating").value(4))
            .andExpect(jsonPath("$.data.matchPercent").value(org.hamcrest.Matchers.nullValue()))
            .andExpect(jsonPath("$.data.comparedCount").value(0));
        // Docs are public only in the local profile; exercise MVC generation in CI as well.
        var docs = MockMvcBuilders.webAppContextSetup(context).build().perform(get("/v3/api-docs"))
            .andExpect(jsonPath("$.info.version").isString())
            .andExpect(jsonPath("$.components.schemas.FittingList.properties.fittings.type").value("array"))
            .andExpect(jsonPath("$.components.schemas.FittingDetail.properties.createdAt.format").value("date-time"))
            .andExpect(jsonPath("$.components.schemas.FittingDetail.properties.photos.type").value("array"))
            .andExpect(jsonPath("$.components.schemas.Comparison.properties.result.enum",
                    org.hamcrest.Matchers.contains("MATCH", "DIFF", "SKIPPED")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.paths['/me/fittings'].post.requestBody.required").value(true))
            .andExpect(jsonPath("$.paths['/me/fittings'].get.responses['200'].content").exists())
            .andExpect(jsonPath("$.paths['/me/fittings'].get.responses['401']").exists())
            .andExpect(jsonPath("$.paths['/fittings/{fittingId}'].get.responses['404']").exists())
            .andExpect(jsonPath("$.components.schemas.FittingDetail.properties.comparisons").exists())
            .andExpect(jsonPath("$.components.schemas.FittingSummary.properties.rank.type").value("integer"))
            .andExpect(jsonPath("$.paths['/me/fittings'].post.responses['201'].content").exists())
            .andExpect(jsonPath("$.paths['/me/fittings'].post.responses['400']").exists())
            .andExpect(jsonPath("$.paths['/me/fittings'].post.responses['401']").exists())
            .andExpect(jsonPath("$.paths['/me/fittings'].post.responses['404']").exists())
            .andExpect(jsonPath("$.components.schemas.CreateFittingRequest.properties.shopName.maxLength").value(100))
            .andExpect(jsonPath("$.components.schemas.CreateFittingRequest.properties.rating.type").value("integer"))
            .andExpect(jsonPath("$.components.schemas.CreateFittingRequest.properties.freeText.maxLength").value(100))
            .andExpect(jsonPath("$.components.schemas.CreateFittingRequest.properties.likedText.description").isNotEmpty())
            .andExpect(jsonPath("$.components.schemas.CreateFittingRequest.properties.dislikedText.description").isNotEmpty())
            .andExpect(jsonPath("$.components.schemas.CreateFittingRequest.properties.likedText.maxLength").value(2000))
            .andExpect(jsonPath("$.components.schemas.CreateFittingRequest.properties.dislikedText.maxLength").value(2000));
        for (var field : List.of("FittingSummary.imageUrl", "FittingSummary.matchPercent",
                "FittingDetail.matchPercent", "FittingDetail.freeText", "FittingDetail.likedText",
                "FittingDetail.dislikedText", "FittingDetail.designId", "FittingDetail.imageUrl",
                "Comparison.baseTagId", "Comparison.baseTagLabel", "Comparison.tagId", "Comparison.tagLabel")) {
            docs.andExpect(jsonPath("$.components.schemas." + field.replace(".", ".properties.") + ".type",
                    org.hamcrest.Matchers.hasItem("null")));
        }
    }

    @Test
    void rejectsLongTextWithKoreanErrorsBeforeAllocatingANumber() throws Exception {
        var fields = Map.of("shopName", "샵 이름은 100자 이내로 입력해 주세요.",
                "likedText", "좋았던 점은 2000자 이내로 입력해 주세요.",
                "dislikedText", "싫었던 점은 2000자 이내로 입력해 주세요.");
        for (var field : fields.entrySet()) {
            var body = json.createObjectNode().put("shopName", "샵").put("rating", 4);
            body.put(field.getKey(), "가".repeat(30_000));
            create(body.toString()).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("COMMON400"))
                    .andExpect(jsonPath("$.message").value(field.getValue()));
        }
        assertThat(db.queryForObject("SELECT next_fitting_no FROM users WHERE user_id = ?", Long.class, owner))
                .isEqualTo(1L);
    }

    @Test
    void createStoresEmptyAndWhitespaceOnlyReviewsAsNull() throws Exception {
        long id = saveRecord("""
                {"shopName":"샵","rating":4,"likedText":"","dislikedText":" \\t\\n　"}
                """);
        assertThat(db.queryForMap("SELECT liked_text, disliked_text FROM fitting_records WHERE fitting_id = ?", id))
                .containsEntry("liked_text", null).containsEntry("disliked_text", null);
    }

    @Test
    void patchClearsOnlyProvidedBlankReviewsAndKeepsNonblankTextVerbatim() throws Exception {
        long id = saveRecord("""
                {"shopName":"샵","rating":4,"likedText":"진주","dislikedText":" 무게 "}
                """);
        String select = "SELECT liked_text, disliked_text FROM fitting_records WHERE fitting_id = ?";
        edit(id, """
                {"likedText":" \\t　"}
                """).andExpect(status().isOk());
        assertThat(db.queryForMap(select, id)).containsEntry("liked_text", null).containsEntry("disliked_text", " 무게 ");

        edit(id, """
                {"likedText":" 레이스 ","dislikedText":""}
                """).andExpect(status().isOk());
        assertThat(db.queryForMap(select, id)).containsEntry("liked_text", " 레이스 ").containsEntry("disliked_text", null);
    }

    @Test
    void normalizesFreeTextAndCountsUnicodeCodePoints() throws Exception {
        var emoji = "😀".repeat(100);
        var body = json.createObjectNode().put("shopName", emoji).put("rating", 4)
                .put("likedText", "😀".repeat(2000)).put("dislikedText", "가".repeat(2000));
        create(body.put("freeText", " " + emoji + " ").toString()).andExpect(status().isCreated());
        create(body.put("freeText", emoji + "😀").toString()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON400"))
                .andExpect(jsonPath("$.message").value("기타 글은 100자 이내로 입력해 주세요."));
        create(body.put("freeText", "   ").toString()).andExpect(status().isCreated());
        assertThat(db.queryForList("SELECT free_text FROM fitting_records WHERE user_id = ? ORDER BY dress_no",
                String.class, owner)).containsExactly(emoji, null);
    }

    @Test
    void givesKoreanMessagesForRequiredFieldsRatingAndPhotoIds() throws Exception {
        var invalid = Map.of(
                "{\"shopName\":\" \",\"rating\":4}", "샵 이름을 입력해 주세요.",
                "{\"shopName\":\"샵\"}", "별점을 입력해 주세요.",
                "{\"shopName\":\"샵\",\"rating\":6}", "별점은 1부터 5까지의 정수로 입력해 주세요.",
                "{\"shopName\":\"샵\",\"rating\":4,\"photoMediaIds\":[null]}", "사진 ID를 입력해 주세요.",
                "{\"shopName\":\"샵\",\"rating\":4,\"photoMediaIds\":[0]}", "사진 ID는 양수여야 합니다.");
        for (var entry : invalid.entrySet()) {
            create(entry.getKey()).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("COMMON400"))
                    .andExpect(jsonPath("$.message").value(entry.getValue()));
        }
    }

    @Test
    void rejectsAnonymousAndInvalidInput() throws Exception {
        mvc.perform(post("/me/fittings").contentType(MediaType.APPLICATION_JSON)
                .content("{\"shopName\":\"샵\",\"rating\":4}"))
            .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH401"));
        for (var body : List.of("{\"shopName\":\" \",\"rating\":4}", "{\"shopName\":\"샵\",\"rating\":6}",
                "{\"shopName\":\"샵\",\"rating\":3.5}",
                "{\"shopName\":\"샵\",\"rating\":4,\"freeText\":\"" + "가".repeat(101) + "\"}")) {
            create(body).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMMON400"));
        }
        for (var tags : List.of("[11,12]", "[123456]", "[null]")) {
            create("{\"shopName\":\"샵\",\"rating\":4,\"tagIds\":" + tags + "}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TOUR4001"));
        }
    }

    @Test
    void savesTagsAndAttachmentsWithoutAssumingABuilderInputIsTheLatestSuccessfulBase() throws Exception {
        long input = design(owner, "BUILDER_INPUT", "BASE");
        db.update("INSERT INTO design_tags (design_id, category_code, tag_id) VALUES (?, 'SILHOUETTE', 11)", input);
        long reference = design(owner, "GENERATED", "FITTING");
        db.update("UPDATE dress_designs SET image_key = 'designs/ref.png' WHERE design_id = ?", reference);
        long photo = photo(owner);
        create("""
                {"shopName":"샵","rating":5,"tagIds":[11,21,31,41,51,62],"freeText":"진주",
                 "likedText":"밝은 느낌","dislikedText":"무게","designId":%d,"photoMediaIds":[%d]}
                """.formatted(reference, photo))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.data.matchPercent").value(org.hamcrest.Matchers.nullValue()))
            .andExpect(jsonPath("$.data.comparedCount").value(0)).andExpect(jsonPath("$.data.matchedCount").value(0));
        var saved = db.queryForMap("""
                SELECT r.fitting_id, r.dress_no, r.reference_design_id, r.liked_text, r.disliked_text, r.free_text,
                       p.mime_type, p.byte_size FROM fitting_records r
                JOIN fitting_photos p ON p.fitting_id = r.fitting_id WHERE p.media_id = ?
                """, photo);
        assertThat(saved).containsEntry("reference_design_id", reference).containsEntry("free_text", "진주")
                .containsEntry("dress_no", 1L).containsEntry("mime_type", "image/png")
                .containsEntry("liked_text", "밝은 느낌").containsEntry("disliked_text", "무게");
        assertThat(((Number) saved.get("byte_size")).longValue()).isEqualTo(256L);
        mvc.perform(get("/me/fittings").with(user(Long.toString(owner))))
                .andExpect(jsonPath("$.data.fittings[0].imageUrl", org.hamcrest.Matchers.endsWith("/files/designs/ref.png")));
        mvc.perform(get("/fittings/{id}", saved.get("fitting_id")).with(user(Long.toString(owner))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.designId").value(reference))
                .andExpect(jsonPath("$.data.photos[0].mediaId").value(photo))
                .andExpect(jsonPath("$.data.freeText").value("진주"))
                .andExpect(jsonPath("$.data.likedText").value("밝은 느낌"))
                .andExpect(jsonPath("$.data.dislikedText").value("무게"));
        assertThat(db.queryForList("SELECT tag_id FROM fitting_tags WHERE fitting_id = ?", Long.class, saved.get("fitting_id")))
                .containsExactlyInAnyOrder(11L, 21L, 31L, 41L, 51L, 62L);
        create("{\"shopName\":\"샵\",\"rating\":4,\"designId\":" + reference + "}")
            .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("DESIGN404"));
    }

    @Test
    void invalidAttachmentsRollBackNumberTagsAndEarlierPhotoClaims() throws Exception {
        long own = photo(owner);
        long foreign = photo(other);
        create("""
                {"shopName":"샵","rating":4,"tagIds":[11],"photoMediaIds":[%d,%d]}
                """.formatted(own, foreign)).andExpect(status().isBadRequest());
        assertThat(db.queryForObject("SELECT fitting_id FROM fitting_photos WHERE media_id = ?", Long.class, own)).isNull();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM fitting_records WHERE user_id = ?", Long.class, owner))
                .isZero();
        for (long invalid : List.of(design(other, "GENERATED", "FITTING"),
                design(owner, "GENERATED", "BASE"), design(owner, "BUILDER_INPUT", "FITTING"))) {
            create("{\"shopName\":\"샵\",\"rating\":4,\"designId\":" + invalid + "}")
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("DESIGN404"));
        }
        create("{\"shopName\":\"샵\",\"rating\":4,\"photoMediaIds\":[" + own + "]}")
            .andExpect(status().isCreated()).andExpect(jsonPath("$.data.sequenceNo").value(1));
    }

    private long saveRecord(String body) throws Exception {
        return json.readTree(create(body).andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsByteArray()).get("data").get("fittingId").asLong();
    }

    private ResultActions edit(long id, String body) throws Exception {
        return mvc.perform(patch("/fittings/{id}", id).with(user(Long.toString(owner))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions remove(long id) throws Exception {
        return mvc.perform(delete("/fittings/{id}", id).with(user(Long.toString(owner))).with(csrf()));
    }

    private List<Long> photos(long id) {
        return db.queryForList("SELECT media_id FROM fitting_photos WHERE fitting_id = ?", Long.class, id);
    }

    @Test
    void patchPreservesOmittedFieldsAndRejectsInvalidReplacements() throws Exception {
        long old = photo(owner), fresh = photo(owner), foreign = photo(other), taken = photo(owner);
        long ref = design(owner, "GENERATED", "FITTING");
        long first = saveRecord("""
                {"shopName":"가","rating":2,"tagIds":[11],"likedText":"진주","designId":%d,"photoMediaIds":[%d]}
                """.formatted(ref, old));
        long second = saveRecord("""
                {"shopName":"나","rating":4,"photoMediaIds":[%d]}
                """.formatted(taken));
        edit(first, "{\"rating\":5}").andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("드레스 기록을 수정했습니다."))
                .andExpect(jsonPath("$.data.length()").value(7))
                .andExpect(jsonPath("$.data.fittingId").value(first))
                .andExpect(jsonPath("$.data.name").value("1번 드레스"))
                .andExpect(jsonPath("$.data.shopName").value("가"))
                .andExpect(jsonPath("$.data.rating").value(5))
                .andExpect(jsonPath("$.data.matchPercent").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.matchedCount").value(0))
                .andExpect(jsonPath("$.data.comparedCount").value(0));
        assertThat(db.queryForList("SELECT fitting_id FROM fitting_records WHERE user_id=? ORDER BY rating DESC",
                Long.class, owner)).containsExactly(first, second);
        for (long invalid : List.of(foreign, taken, fresh)) {
            edit(first, """
                    {"shopName":"변경","photoMediaIds":[%d,%d]}
                    """.formatted(fresh, invalid)).andExpect(status().isBadRequest());
        }
        assertThat(db.queryForMap("SELECT * FROM fitting_records WHERE fitting_id=?", first))
                .containsEntry("dress_no", 1L).containsEntry("shop_name", "가")
                .containsEntry("liked_text", "진주").containsEntry("reference_design_id", ref);
        assertThat(photos(first)).containsExactly(old);
        assertThat(photos(second)).containsExactly(taken);
        assertThat(db.queryForObject("SELECT fitting_id FROM fitting_photos WHERE media_id=?", Long.class, fresh)).isNull();
        edit(first, """
                {"photoMediaIds":[%d,%d],"tagIds":[21],"shopName":" 샵 ","freeText":" 진주 ","likedText":null}
                """.formatted(old, fresh)).andExpect(status().isOk());
        assertThat(photos(first)).containsExactlyInAnyOrder(old, fresh);
        assertThat(db.queryForMap("SELECT * FROM fitting_records WHERE fitting_id=?", first))
                .containsEntry("shop_name", "샵").containsEntry("free_text", "진주").containsEntry("liked_text", null);
        assertThat(db.queryForList("SELECT tag_id FROM fitting_tags WHERE fitting_id=?", Long.class, first))
                .containsExactly(21L);
        edit(first, """
                {"photoMediaIds":[],"tagIds":[],"designId":null}
                """).andExpect(status().isOk());
        assertThat(photos(first)).isEmpty();
        assertThat(db.queryForList("SELECT * FROM fitting_tags WHERE fitting_id=?", first)).isEmpty();
        assertThat(db.queryForList("SELECT * FROM dress_designs WHERE design_id=?", ref)).isEmpty();
    }

    @Test
    void mutationContractAndAccessChecks() throws Exception {
        long id = saveRecord("{\"shopName\":\"가\",\"rating\":2}");
        for (String body : List.of("{}", "{\"rating\":null}", "{\"rating\":3.5}", "{\"rating\":6}",
                "{\"shopName\":null}", "{\"shopName\":\" \"}", "{\"tagIds\":[11,12]}", "{\"photoMediaIds\":null}",
                "{\"freeText\":\"" + "😀".repeat(101) + "\"}")) {
            edit(id, body).andExpect(status().isBadRequest());
        }
        edit(id, "{\"rating\":4.5}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("별점은 1부터 5까지의 정수로 입력해 주세요."));
        edit(id, "{\"photoMediaIds\":[null]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("사진 ID를 입력해 주세요."));
        edit(id, "{\"designId\":" + design(owner, "GENERATED", "BASE") + "}")
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("DESIGN404"));
        for (var request : List.of(patch("/fittings/" + id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"rating\":5}"), delete("/fittings/" + id))) {
            mvc.perform(request.with(csrf())).andExpect(status().isUnauthorized());
            mvc.perform(request.with(user(Long.toString(other)))).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("TOUR404"));
        }
        assertThat(db.queryForObject("SELECT rating FROM fitting_records WHERE fitting_id=?", Integer.class, id)).isEqualTo(2);
        MockMvcBuilders.webAppContextSetup(context).build().perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.version").isNotEmpty())
                .andExpect(jsonPath("$.paths['/fittings/{fittingId}'].patch.responses['200'].content").exists())
                .andExpect(jsonPath("$.paths['/fittings/{fittingId}'].patch.responses['400']").exists())
                .andExpect(jsonPath("$.paths['/fittings/{fittingId}'].patch.responses['401']").exists())
                .andExpect(jsonPath("$.paths['/fittings/{fittingId}'].delete.responses['404']").exists())
                .andExpect(jsonPath("$.paths['/fittings/{fittingId}'].delete.responses['200'].content").exists())
                .andExpect(jsonPath("$.components.schemas.FittingUpdated.properties.length()").value(7))
                .andExpect(jsonPath("$.components.schemas.FittingUpdated.properties.matchPercent.type",
                        org.hamcrest.Matchers.hasItem("null")))
                .andExpect(jsonPath("$.components.schemas.UpdateFittingRequest.properties.freeText.maxLength").value(100))
                .andExpect(jsonPath("$.components.schemas.UpdateFittingRequest.properties.likedText.description").isNotEmpty())
                .andExpect(jsonPath("$.components.schemas.UpdateFittingRequest.properties.dislikedText.description").isNotEmpty())
                .andExpect(jsonPath("$.components.schemas.UpdateFittingRequest.properties.rating.type").value("integer"))
                .andExpect(jsonPath("$.components.schemas.UpdateFittingRequest.properties.rating.maximum").value(5));
    }

    @Test
    @Transactional
    void cleanupKeepsSharedImageUntilTheLastFittingIsDeleted() throws Exception {
        long firstDesign = design(owner, "GENERATED", "FITTING");
        long secondDesign = design(owner, "GENERATED", "FITTING");
        String key = "designs/" + UUID.randomUUID() + ".png";
        db.update("UPDATE dress_designs SET image_key = ? WHERE design_id IN (?, ?)", key, firstDesign, secondDesign);
        long first = saveRecord("""
                {"shopName":"가","rating":4,"designId":%d}
                """.formatted(firstDesign));
        long second = saveRecord("""
                {"shopName":"나","rating":5,"designId":%d}
                """.formatted(secondDesign));
        var files = mock(ImageStorage.class);
        when(files.tryDelete(key)).thenReturn(true);
        var cleanup = new FittingFileCleanup(new FittingCleanupRepository(db), files);
        String queued = "SELECT cleanup_id FROM fitting_file_cleanup WHERE storage_key = ?";

        remove(first).andExpect(status().isOk());
        assertThat(db.queryForList(queued, Long.class, key)).hasSize(1);
        cleanup.runBatch();
        verify(files, never()).tryDelete(key);
        assertThat(db.queryForList(queued, Long.class, key)).isEmpty();
        mvc.perform(get("/fittings/{id}", second).with(user(Long.toString(owner))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.designId").value(secondDesign))
                .andExpect(jsonPath("$.data.imageUrl").value(storage.urlOf(key)));

        remove(second).andExpect(status().isOk());
        cleanup.runBatch();
        verify(files).tryDelete(key);
        assertThat(db.queryForList(queued, Long.class, key)).isEmpty();
    }

    @Test
    void deleteCascadesOnlyTheOwnedFittingAndRetriesFailedFileCleanup() throws Exception {
        long input = design(owner, "BUILDER_INPUT", "FITTING");
        long ref = design(owner, "GENERATED", "FITTING");
        long base = design(owner, "GENERATED", "BASE");
        long media = photo(owner);
        String key = db.queryForObject("SELECT storage_key FROM fitting_photos WHERE media_id=?", String.class, media);
        String shared = "designs/" + UUID.randomUUID() + ".png";
        db.update("UPDATE dress_designs SET image_key=? WHERE design_id IN (?,?)", shared, ref, base);
        db.update("""
                INSERT INTO image_generation_jobs(user_id,input_design_id,result_design_id,request_key,status)
                VALUES (?,?,?,'test','SUCCEEDED')
                """, owner, input, ref);
        long id = saveRecord("""
                {"shopName":"가","rating":2,"tagIds":[11],"designId":%d,"photoMediaIds":[%d]}
                """.formatted(ref, media));
        long otherRecord = saveRecord("{\"shopName\":\"나\",\"rating\":3}");
        remove(id).andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("드레스 기록을 삭제했습니다."))
                .andExpect(jsonPath("$.data").value(org.hamcrest.Matchers.nullValue()));
        remove(id).andExpect(status().isNotFound());
        edit(id, "{\"rating\":4}").andExpect(status().isNotFound());
        assertThat(photos(id)).isEmpty();
        assertThat(db.queryForList("SELECT * FROM fitting_tags WHERE fitting_id=?", id)).isEmpty();
        assertThat(db.queryForList("SELECT * FROM image_generation_jobs WHERE result_design_id=?", ref)).isEmpty();
        assertThat(db.queryForList("SELECT design_id FROM dress_designs WHERE user_id=?", Long.class, owner))
                .containsExactlyInAnyOrder(input, base);
        var failingStorage = mock(ImageStorage.class);
        when(failingStorage.tryDelete(key)).thenReturn(false, true);
        var tasks = new FittingCleanupRepository(db);
        var cleanup = new FittingFileCleanup(tasks, failingStorage);
        cleanup.runBatch();
        verify(failingStorage, never()).tryDelete(shared);
        assertThat(db.update("UPDATE fitting_file_cleanup SET retry_at=NOW(6) WHERE storage_key=?", key)).isOne();
        cleanup.runBatch();
        verify(failingStorage, times(2)).tryDelete(key);
        assertThat(db.queryForList("SELECT * FROM fitting_file_cleanup WHERE storage_key=?", key)).isEmpty();
        remove(otherRecord).andExpect(status().isOk()).andExpect(jsonPath("$.data").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    void ratingChangeReordersListAndDeletedRecordDisappearsFromDetailAndList() throws Exception {
        long first = saveRecord("{\"shopName\":\"가\",\"rating\":2}");
        long second = saveRecord("{\"shopName\":\"나\",\"rating\":4}");
        var auth = user(Long.toString(owner));
        mvc.perform(get("/me/fittings").with(auth)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fittings[0].fittingId").value(second));
        edit(first, "{\"rating\":5}").andExpect(status().isOk());
        mvc.perform(get("/me/fittings").with(auth)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fittings[0].fittingId").value(first));
        mvc.perform(get("/fittings/" + first).with(auth)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rank").value(1));
        remove(first).andExpect(status().isOk());
        mvc.perform(get("/fittings/" + first).with(auth)).andExpect(status().isNotFound());
        mvc.perform(get("/me/fittings").with(auth)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fittings.length()").value(1))
                .andExpect(jsonPath("$.data.fittings[0].fittingId").value(second));
    }

    @Test
    void deletedUserCannotAcquireANumber() throws Exception {
        db.update("DELETE FROM users WHERE user_id = ?", owner);
        create("{\"shopName\":\"샵\",\"rating\":4}").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH401"));
    }

    @Test
    void concurrentFirstWritesReceiveDistinctNumbers() throws Exception {
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        Callable<Long> save = () -> {
            ready.countDown();
            if (!start.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting for concurrent requests");
            }
            var response = create("{\"shopName\":\"샵\",\"rating\":4}").andExpect(status().isCreated())
                    .andReturn().getResponse().getContentAsByteArray();
            return json.readTree(response).get("data").get("sequenceNo").asLong();
        };
        try (var workers = Executors.newFixedThreadPool(2)) {
            var first = workers.submit(save);
            var second = workers.submit(save);
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(1L, 2L);
        }
    }
}
