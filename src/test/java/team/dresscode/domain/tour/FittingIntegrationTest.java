package team.dresscode.domain.tour;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ThreadLocalRandom;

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
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "springdoc.api-docs.enabled=true")
class FittingIntegrationTest {
    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    MockMvc mvc;
    final long owner = ThreadLocalRandom.current().nextLong(1_000_000_000_000L, Long.MAX_VALUE - 1);
    final long other = owner + 1;

    @BeforeEach
    void setup() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @AfterEach
    void cleanFixtures() {
        db.update("DELETE FROM fitting_photos WHERE owner_user_id IN (?, ?)", owner, other);
        db.update("DELETE FROM fitting_records WHERE owner_user_id IN (?, ?)", owner, other);
        db.update("DELETE FROM fitting_sequences WHERE owner_user_id IN (?, ?)", owner, other);
        db.update("DELETE FROM dress_designs WHERE owner_user_id IN (?, ?) AND kind = 'GENERATED'", owner, other);
        db.update("DELETE FROM dress_designs WHERE owner_user_id IN (?, ?)", owner, other);
    }

    private ResultActions create(String body) throws Exception {
        return mvc.perform(post("/me/fittings").with(user(Long.toString(owner))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private long photo(long user) {
        var key = UUID.randomUUID().toString();
        db.update("INSERT INTO fitting_photos (owner_user_id, file_key) VALUES (?, ?)", user, key);
        return db.queryForObject("SELECT id FROM fitting_photos WHERE file_key = ?", Long.class, key);
    }

    private long design(long user, String kind, String usage, Long parent) {
        var marker = UUID.randomUUID().toString();
        db.update("""
                INSERT INTO dress_designs (owner_user_id, kind, usage_type, parent_design_id, free_text)
                VALUES (?, ?, ?, ?, ?)
                """, user, kind, usage, parent, marker);
        return db.queryForObject("SELECT id FROM dress_designs WHERE owner_user_id = ? AND free_text = ?",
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
        MockMvcBuilders.webAppContextSetup(context).build().perform(get("/v3/api-docs"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.paths['/me/fittings'].post.requestBody.required").value(true))
            .andExpect(jsonPath("$.paths['/me/fittings'].post.responses['201'].content").exists())
            .andExpect(jsonPath("$.paths['/me/fittings'].post.responses['400']").exists())
            .andExpect(jsonPath("$.paths['/me/fittings'].post.responses['401']").exists())
            .andExpect(jsonPath("$.paths['/me/fittings'].post.responses['404']").exists());
    }

    @Test
    void rejectsAnonymousAndInvalidInput() throws Exception {
        mvc.perform(post("/me/fittings").contentType(MediaType.APPLICATION_JSON)
                .content("{\"shopName\":\"샵\",\"rating\":4}"))
            .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH401"));
        mvc.perform(post("/me/fittings").with(user(Long.toString(owner)))
                .contentType(MediaType.APPLICATION_JSON).content("{\"shopName\":\"샵\",\"rating\":4}"))
            .andExpect(status().isForbidden());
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
    void latestGeneratedBaseUsesInputTagsAndCountsOnlySharedCategories() throws Exception {
        long base = design(owner, "BUILDER_INPUT", "BASE", null);
        String[] categories = {"SILHOUETTE", "MATERIAL", "NECKLINE", "SHOULDER", "WAIST", "EMBELLISHMENT"};
        for (int i = 0; i < categories.length; i++) {
            db.update("INSERT INTO design_tags (design_id, category_code, tag_id) VALUES (?, ?, ?)",
                    base, categories[i], (i + 1) * 10 + 1);
        }
        design(owner, "GENERATED", "BASE", base);
        design(owner, "BUILDER_INPUT", "BASE", null);
        long reference = design(owner, "GENERATED", "FITTING", null);
        long photo = photo(owner);
        create("""
                {"shopName":"샵","rating":5,"tagIds":[11,21,31,41,51,62],"freeText":"진주",
                 "likedText":"밝은 느낌","dislikedText":"무게","designId":%d,"photoMediaIds":[%d]}
                """.formatted(reference, photo))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.data.matchPercent").value(83))
            .andExpect(jsonPath("$.data.comparedCount").value(6)).andExpect(jsonPath("$.data.matchedCount").value(5));
        var saved = db.queryForMap("""
                SELECT r.id, r.design_id, r.liked_text, r.disliked_text, r.free_text FROM fitting_records r
                JOIN fitting_photos p ON p.fitting_id = r.id WHERE p.id = ?
                """, photo);
        assertThat(saved).containsEntry("design_id", reference).containsEntry("free_text", "진주")
                .containsEntry("liked_text", "밝은 느낌").containsEntry("disliked_text", "무게");
        create("{\"shopName\":\"샵\",\"rating\":2,\"tagIds\":[12]}")
            .andExpect(status().isCreated()).andExpect(jsonPath("$.data.matchPercent").value(0))
            .andExpect(jsonPath("$.data.comparedCount").value(1));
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
        assertThat(db.queryForObject("SELECT fitting_id FROM fitting_photos WHERE id = ?", Long.class, own)).isNull();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM fitting_records WHERE owner_user_id = ?", Long.class, owner))
                .isZero();
        for (long invalid : List.of(design(other, "GENERATED", "FITTING", null),
                design(owner, "GENERATED", "BASE", null), design(owner, "BUILDER_INPUT", "FITTING", null))) {
            create("{\"shopName\":\"샵\",\"rating\":4,\"designId\":" + invalid + "}")
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("DESIGN404"));
        }
        create("{\"shopName\":\"샵\",\"rating\":4,\"photoMediaIds\":[" + own + "]}")
            .andExpect(status().isCreated()).andExpect(jsonPath("$.data.sequenceNo").value(1));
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
