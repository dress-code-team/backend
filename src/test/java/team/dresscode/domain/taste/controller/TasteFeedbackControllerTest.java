package team.dresscode.domain.taste.controller;

import java.util.List;
import java.util.Map;
import java.util.UUID;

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
import team.dresscode.domain.auth.service.AccessTokenService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"storage.public-base-url=http://test.local", "springdoc.api-docs.enabled=true"})
@Transactional
class TasteFeedbackControllerTest {
    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate db;
    @Autowired AccessTokenService accessTokens;
    MockMvc mvc;
    long user;
    long other;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        user = createUser();
        other = createUser();
    }

    private long createUser() {
        var subject = UUID.randomUUID().toString();
        db.update("INSERT INTO users (auth_subject, nickname) VALUES (?, '테스트')", subject);
        return db.queryForObject("SELECT user_id FROM users WHERE auth_subject = ?", Long.class, subject);
    }

    /** 태그를 정해서 기본 이미지를 하나 만든다. 시드 이미지와 섞이지 않게 테스트마다 따로 만든다. */
    private long curated(Map<String, Integer> tagIdByCategory) {
        var key = "designs/curated/test-" + UUID.randomUUID() + ".webp";
        db.update("INSERT INTO dress_designs (kind, image_key) VALUES ('CURATED', ?)", key);
        long id = db.queryForObject("SELECT design_id FROM dress_designs WHERE image_key = ?", Long.class, key);
        tagIdByCategory.forEach((category, tagId) -> db.update(
                "INSERT INTO design_tags (design_id, category_code, tag_id) VALUES (?, ?, ?)", id, category, tagId));
        return id;
    }

    private ResultActions save(long as, Object designId, String preference) throws Exception {
        return mvc.perform(post("/feedbacks").header("Authorization", "Bearer " + accessTokens.issue(as, null))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"designId\": " + designId + ", \"preference\": " + preference + "}"));
    }

    private ResultActions getAs(long as, String path) throws Exception {
        return mvc.perform(get(path).header("Authorization", "Bearer " + accessTokens.issue(as, null)));
    }

    /** 최근 순 확인을 위해 누른 시각을 n분 전으로 옮긴다. */
    private void pressedMinutesAgo(long designId, int minutes) {
        db.update("""
                UPDATE taste_feedback SET updated_at = TIMESTAMPADD(MINUTE, ?, CURRENT_TIMESTAMP(6))
                WHERE user_id = ? AND design_id = ?
                """, -minutes, user, designId);
    }

    @Test
    void savesNewFeedbackThenOverwritesTheSameImage() throws Exception {
        long design = curated(Map.of("SILHOUETTE", 11));

        save(user, design, "\"LIKE\"")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.code").value("COMMON201"))
                .andExpect(jsonPath("$.message").value("저장했습니다."))
                .andExpect(jsonPath("$.data.feedbackId").isNumber())
                .andExpect(jsonPath("$.data.designId").value(design))
                .andExpect(jsonPath("$.data.preference").value("LIKE"));
        long feedbackId = db.queryForObject(
                "SELECT feedback_id FROM taste_feedback WHERE user_id = ? AND design_id = ?", Long.class, user, design);

        save(user, design, "\"DISLIKE\"")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("COMMON200"))
                .andExpect(jsonPath("$.data.feedbackId").value(feedbackId))
                .andExpect(jsonPath("$.data.preference").value("DISLIKE"));
        // 같은 값을 다시 보내도 덮어쓴 것으로 본다.
        save(user, design, "\"DISLIKE\"").andExpect(status().isOk());

        assertThat(db.queryForList("SELECT preference FROM taste_feedback WHERE user_id = ? AND design_id = ?",
                String.class, user, design)).containsExactly("DISLIKE");
        // 다른 사용자의 평가는 따로 저장된다.
        save(other, design, "\"LIKE\"").andExpect(status().isCreated());
        assertThat(db.queryForObject("SELECT COUNT(*) FROM taste_feedback WHERE design_id = ?", Integer.class, design))
                .isEqualTo(2);
    }

    @Test
    void rejectsInvalidRequest() throws Exception {
        long design = curated(Map.of("SILHOUETTE", 11));

        for (var preference : new String[] {"\"LOVE\"", "\"like\"", "null", "1"}) {
            save(user, design, preference)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("COMMON400"));
        }
        save(user, "null", "\"LIKE\"").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON400"));
        save(user, "\"abc\"", "\"LIKE\"").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON400"));
        assertThat(db.queryForObject("SELECT COUNT(*) FROM taste_feedback WHERE user_id = ?", Integer.class, user))
                .isZero();
    }

    @Test
    void acceptsOnlyCuratedDesigns() throws Exception {
        db.update("INSERT INTO dress_designs (user_id, kind, usage_type, image_key) VALUES (?, 'GENERATED', 'BASE', 'designs/mine.webp')",
                user);
        long generated = db.queryForObject(
                "SELECT design_id FROM dress_designs WHERE user_id = ? AND kind = 'GENERATED'", Long.class, user);
        db.update("INSERT INTO dress_designs (user_id, kind, usage_type) VALUES (?, 'BUILDER_INPUT', 'BASE')", user);
        long input = db.queryForObject(
                "SELECT design_id FROM dress_designs WHERE user_id = ? AND kind = 'BUILDER_INPUT'", Long.class, user);

        for (long design : new long[] {generated, input, 999_999_999L}) {
            save(user, design, "\"LIKE\"")
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("TASTE404"));
        }
    }

    @Test
    void listsMineRecentFirstAndFiltersByPreference() throws Exception {
        long first = curated(Map.of("SILHOUETTE", 11));
        long second = curated(Map.of("SILHOUETTE", 12));
        long third = curated(Map.of("SILHOUETTE", 13));
        save(user, first, "\"LIKE\"");
        save(user, second, "\"DISLIKE\"");
        save(user, third, "\"LIKE\"");
        save(other, first, "\"DISLIKE\"");
        pressedMinutesAgo(first, 30);
        pressedMinutesAgo(second, 20);
        pressedMinutesAgo(third, 10);

        getAs(user, "/feedbacks")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("COMMON200"))
                .andExpect(jsonPath("$.data.content[*].designId").value(
                        contains((int) third, (int) second, (int) first)))
                .andExpect(jsonPath("$.data.content[0].feedbackId").isNumber())
                .andExpect(jsonPath("$.data.content[0].preference").value("LIKE"))
                .andExpect(jsonPath("$.data.content[0].imageUrl").value(
                        org.hamcrest.Matchers.startsWith("http://test.local/files/designs/curated/test-")))
                .andExpect(jsonPath("$.data.content[0].createdAt").value(org.hamcrest.Matchers.endsWith("+09:00")))
                .andExpect(jsonPath("$.data.page").value(0))
                .andExpect(jsonPath("$.data.size").value(20))
                .andExpect(jsonPath("$.data.totalElements").value(3))
                .andExpect(jsonPath("$.data.totalPages").value(1));
        getAs(user, "/feedbacks?preference=LIKE")
                .andExpect(jsonPath("$.data.content[*].designId").value(contains((int) third, (int) first)))
                .andExpect(jsonPath("$.data.totalElements").value(2));
        getAs(user, "/feedbacks?preference=DISLIKE")
                .andExpect(jsonPath("$.data.content[*].designId").value(contains((int) second)));
        getAs(user, "/feedbacks?page=1&size=2")
                .andExpect(jsonPath("$.data.content[*].designId").value(contains((int) first)))
                .andExpect(jsonPath("$.data.totalElements").value(3))
                .andExpect(jsonPath("$.data.totalPages").value(2));

        // createdAt은 처음 누른 실제 시각이다(시간대가 어긋나면 몇 시간씩 차이 난다).
        var body = getAs(user, "/feedbacks").andReturn().getResponse().getContentAsString();
        var createdAt = java.time.OffsetDateTime.parse(
                com.jayway.jsonpath.JsonPath.<String>read(body, "$.data.content[0].createdAt"));
        assertThat(createdAt.toInstant()).isBetween(java.time.Instant.now().minusSeconds(60), java.time.Instant.now());

        // 다시 누르면 맨 앞으로 온다.
        save(user, first, "\"DISLIKE\"");
        getAs(user, "/feedbacks").andExpect(jsonPath("$.data.content[0].designId").value(first))
                .andExpect(jsonPath("$.data.totalElements").value(3));
    }

    @Test
    void listIsEmptyWithoutFeedbackAndRejectsInvalidQuery() throws Exception {
        getAs(user, "/feedbacks")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content", hasSize(0)))
                .andExpect(jsonPath("$.data.totalElements").value(0))
                .andExpect(jsonPath("$.data.totalPages").value(0));
        getAs(user, "/feedbacks?size=50").andExpect(status().isOk());
        for (var query : List.of("preference=LOVE", "page=-1", "page=abc", "size=0", "size=51",
                "page=2147483647&size=50")) {
            getAs(user, "/feedbacks?" + query)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("COMMON400"));
        }
    }

    @Test
    void summaryIsEmptyWithoutFeedback() throws Exception {
        getAs(user, "/feedbacks/summary")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.feedbackCount").value(0))
                .andExpect(jsonPath("$.data.categories[*].categoryCode").value(contains(
                        "SILHOUETTE", "MATERIAL", "NECKLINE", "SHOULDER", "WAIST", "EMBELLISHMENT")))
                .andExpect(jsonPath("$.data.categories[*].suggestedTagId").value(
                        contains(nullValue(), nullValue(), nullValue(), nullValue(), nullValue(), nullValue())))
                .andExpect(jsonPath("$.data.categories[0].tags", hasSize(0)));
    }

    @Test
    void summarySuggestsTheTagWithTheHighestLikeMinusDislike() throws Exception {
        // SILHOUETTE: A라인 좋아요 2, 벨라인 좋아요 1·싫어요 1 → A라인
        // MATERIAL: 실크 좋아요 1, 새틴 좋아요 1 → 동점이라 더 최근에 좋아요를 누른 새틴
        // NECKLINE: 하트넥 싫어요 2 → 좋아요가 없어 null
        // SHOULDER: 오프숄더 좋아요 2·싫어요 1(1점), 끈 좋아요 1(1점) → 동점이라 더 최근에 좋아요를 누른 끈
        // WAIST: 하이 좋아요 1·싫어요 1(0점) → null
        // EMBELLISHMENT: 평가한 이미지에 없음
        long a = curated(Map.of("SILHOUETTE", 11, "MATERIAL", 21, "SHOULDER", 41, "WAIST", 51));
        long b = curated(Map.of("SILHOUETTE", 11, "MATERIAL", 22, "SHOULDER", 41));
        long c = curated(Map.of("SILHOUETTE", 12, "SHOULDER", 43));
        long d = curated(Map.of("SILHOUETTE", 12, "NECKLINE", 31, "SHOULDER", 41, "WAIST", 51));
        long e = curated(Map.of("NECKLINE", 31));
        save(user, a, "\"LIKE\"");
        save(user, b, "\"LIKE\"");
        save(user, c, "\"LIKE\"");
        save(user, d, "\"DISLIKE\"");
        save(user, e, "\"DISLIKE\"");
        pressedMinutesAgo(a, 5);
        pressedMinutesAgo(b, 4);
        pressedMinutesAgo(c, 3);
        // 다른 사용자의 평가는 섞이지 않는다.
        save(other, d, "\"LIKE\"");
        save(other, e, "\"LIKE\"");

        getAs(user, "/feedbacks/summary")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.feedbackCount").value(5))
                .andExpect(jsonPath("$.data.categories[*].suggestedTagId").value(
                        contains(11, 22, null, 43, null, null)))
                .andExpect(jsonPath("$.data.categories[0].tags[*].tagId").value(contains(11, 12)))
                .andExpect(jsonPath("$.data.categories[0].tags[0].label").value("A라인"))
                .andExpect(jsonPath("$.data.categories[0].tags[0].likeCount").value(2))
                .andExpect(jsonPath("$.data.categories[0].tags[0].dislikeCount").value(0))
                .andExpect(jsonPath("$.data.categories[0].tags[1].likeCount").value(1))
                .andExpect(jsonPath("$.data.categories[0].tags[1].dislikeCount").value(1))
                .andExpect(jsonPath("$.data.categories[1].tags[*].tagId").value(contains(21, 22)))
                .andExpect(jsonPath("$.data.categories[2].tags[0].dislikeCount").value(2))
                // 점수가 같으면 좋아요가 많은 태그가 앞에 온다.
                .andExpect(jsonPath("$.data.categories[3].tags[*].tagId").value(contains(41, 43)))
                .andExpect(jsonPath("$.data.categories[4].tags[0].tagId").value(51))
                .andExpect(jsonPath("$.data.categories[5].tags", hasSize(0)));

        // 싫어요를 좋아요로 바꾸면 그 이미지의 평가 한 건만 바뀐다. A라인과 벨라인이 2점 동점이 되고 방금 누른 벨라인을 고른다.
        save(user, d, "\"LIKE\"").andExpect(status().isOk());
        getAs(user, "/feedbacks/summary")
                .andExpect(jsonPath("$.data.feedbackCount").value(5))
                .andExpect(jsonPath("$.data.categories[0].suggestedTagId").value(12))
                .andExpect(jsonPath("$.data.categories[0].tags[1].likeCount").value(2))
                .andExpect(jsonPath("$.data.categories[0].tags[1].dislikeCount").value(0))
                .andExpect(jsonPath("$.data.categories[3].suggestedTagId").value(41))
                .andExpect(jsonPath("$.data.categories[4].suggestedTagId").value(51));
    }

    @Test
    void summaryBreaksTiesByTheMostRecentLike() throws Exception {
        long first = curated(Map.of("SILHOUETTE", 11, "MATERIAL", 21));
        long second = curated(Map.of("SILHOUETTE", 12, "MATERIAL", 22));
        long third = curated(Map.of("SILHOUETTE", 13, "MATERIAL", 22));
        save(user, first, "\"LIKE\"");
        save(user, second, "\"LIKE\"");
        save(user, third, "\"DISLIKE\"");
        pressedMinutesAgo(first, 1);
        pressedMinutesAgo(second, 3);
        pressedMinutesAgo(third, 0);

        // SILHOUETTE: A라인과 벨라인이 1점 동점 → 더 최근에 좋아요를 누른 A라인. 싫어요는 최근이어도 세지 않는다.
        // MATERIAL: 실크 1점, 새틴 0점 → 실크
        getAs(user, "/feedbacks/summary")
                .andExpect(jsonPath("$.data.categories[0].suggestedTagId").value(11))
                .andExpect(jsonPath("$.data.categories[1].suggestedTagId").value(21));

        // 벨라인 이미지를 다시 좋아요로 누르면 그쪽이 더 최근이 된다.
        save(user, second, "\"LIKE\"").andExpect(status().isOk());
        getAs(user, "/feedbacks/summary")
                .andExpect(jsonPath("$.data.categories[0].suggestedTagId").value(12));

        // 좋아요가 하나도 없으면 고르지 않는다.
        save(user, first, "\"DISLIKE\"");
        save(user, second, "\"DISLIKE\"");
        getAs(user, "/feedbacks/summary")
                .andExpect(jsonPath("$.data.categories[*].suggestedTagId").value(
                        contains(nullValue(), nullValue(), nullValue(), nullValue(), nullValue(), nullValue())));
    }

    @Test
    void feedbackIsRemovedWithTheUserOrTheDesign() throws Exception {
        long design = curated(Map.of("SILHOUETTE", 11));
        long removed = curated(Map.of("SILHOUETTE", 12));
        save(user, design, "\"LIKE\"");
        save(user, removed, "\"LIKE\"");
        save(other, design, "\"LIKE\"");

        db.update("DELETE FROM dress_designs WHERE design_id = ?", removed);
        db.update("DELETE FROM users WHERE user_id = ?", other);

        assertThat(db.queryForList("SELECT user_id FROM taste_feedback WHERE design_id IN (?, ?)", Long.class,
                design, removed)).containsExactly(user);
    }

    @Test
    void requiresLogin() throws Exception {
        mvc.perform(post("/feedbacks").contentType(MediaType.APPLICATION_JSON)
                .content("{\"designId\": 1, \"preference\": \"LIKE\"}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH401"));
        mvc.perform(get("/feedbacks")).andExpect(status().isUnauthorized());
        mvc.perform(get("/feedbacks/summary")).andExpect(status().isUnauthorized());
    }

    @Test
    void documentsTheEndpoints() throws Exception {
        MockMvcBuilders.webAppContextSetup(context).build().perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/feedbacks'].post.requestBody.required").value(true))
                .andExpect(jsonPath("$.paths['/feedbacks'].post.responses['201'].content").exists())
                .andExpect(jsonPath("$.paths['/feedbacks'].post.responses['200'].content").exists())
                .andExpect(jsonPath("$.paths['/feedbacks'].post.responses['400']").exists())
                .andExpect(jsonPath("$.paths['/feedbacks'].post.responses['404']").exists())
                .andExpect(jsonPath("$.paths['/feedbacks'].get.parameters[*].name").value(
                        contains("preference", "page", "size")))
                .andExpect(jsonPath("$.paths['/feedbacks'].get.responses['400']").exists())
                .andExpect(jsonPath("$.paths['/feedbacks/summary'].get.responses['200'].content").exists())
                .andExpect(jsonPath("$.paths['/feedbacks/summary'].get.responses['401']").exists())
                .andExpect(jsonPath("$.components.schemas.FeedbackSummaryCategory.properties.suggestedTagId").exists())
                .andExpect(jsonPath("$.components.schemas.FeedbackListItem.properties.imageUrl").exists());
    }
}
