package team.dresscode.domain.catalog.controller;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import team.dresscode.domain.auth.service.AccessTokenService;
import team.dresscode.domain.design.service.ImageGenerator;
import team.dresscode.domain.design.service.ImageGenerator.GeneratedImage;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 태그 사전에서 받은 ID가 저장과 이미지 생성에서 같은 태그로 처리되는지 확인한다. */
@SpringBootTest(properties = {"storage.local.dir=build/test-storage", "storage.public-base-url=http://test.local"})
class StyleTagIntegrationTest {
    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired AccessTokenService accessTokens;
    @MockitoBean ImageGenerator generator;
    private MockMvc mvc;
    private long user;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        var subject = UUID.randomUUID().toString();
        db.update("INSERT INTO users (auth_subject, nickname) VALUES (?, '테스트')", subject);
        user = db.queryForObject("SELECT user_id FROM users WHERE auth_subject = ?", Long.class, subject);
        when(generator.generate(anyString())).thenReturn(new GeneratedImage(new byte[] {'R'}, "webp"));
    }

    @AfterEach
    void cleanUp() {
        db.update("DELETE FROM fitting_records WHERE user_id = ?", user);
        db.update("DELETE FROM dress_designs WHERE user_id = ?", user);
        db.update("DELETE FROM users WHERE user_id = ?", user);
    }

    private JsonNode data(MockHttpServletRequestBuilder request, int expectedStatus) throws Exception {
        var response = mvc.perform(request.header("Authorization", "Bearer " + accessTokens.issue(user, null)))
                .andExpect(status().is(expectedStatus))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(response).get("data");
    }

    private static MockHttpServletRequestBuilder postJson(String path, String body) {
        return post(path).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private List<String> dictionary() throws Exception {
        var tags = new ArrayList<String>();
        data(get("/style-tags"), 200).get("categories").forEach(category -> category.get("tags").forEach(tag ->
                tags.add(String.join("|", category.get("categoryCode").asString(), tag.get("tagId").asString(),
                        tag.get("code").asString(), tag.get("label").asString()))));
        return tags;
    }

    @Test
    void seedsTheTwentyEightBuilderTags() throws Exception {
        assertThat(dictionary()).containsExactly(
                "SILHOUETTE|11|A_LINE|A라인", "SILHOUETTE|12|BALL_GOWN|벨라인", "SILHOUETTE|13|MERMAID|머메이드",
                "SILHOUETTE|14|SLIM|슬림", "SILHOUETTE|15|EMPIRE|엠파이어",
                "MATERIAL|21|SILK|실크", "MATERIAL|22|SATIN|새틴", "MATERIAL|23|LACE|레이스",
                "MATERIAL|24|TULLE|튤", "MATERIAL|25|MIKADO|미카도",
                "NECKLINE|31|SWEETHEART|하트넥", "NECKLINE|32|V_NECK|브이넥", "NECKLINE|33|SQUARE_NECK|스퀘어넥",
                "NECKLINE|34|BOAT_NECK|보트넥", "NECKLINE|35|HIGH_NECK|하이넥",
                "SHOULDER|41|OFF_SHOULDER|오프숄더", "SHOULDER|42|STRAPLESS|튜브탑", "SHOULDER|43|STRAP|끈",
                "SHOULDER|44|CAP_SLEEVE|캡소매", "SHOULDER|45|LONG_SLEEVE|긴소매",
                "WAIST|51|HIGH|하이", "WAIST|52|NATURAL|내추럴", "WAIST|53|LOW|로우", "WAIST|54|BASQUE|바스크",
                "EMBELLISHMENT|61|NONE|없음", "EMBELLISHMENT|62|SUBTLE|은은하게",
                "EMBELLISHMENT|63|MODERATE|보통", "EMBELLISHMENT|64|GLAMOROUS|화려하게");
    }

    @Test
    void savesTheSameTagInDesignFittingAndImagePrompt() throws Exception {
        var mermaid = data(get("/style-tags?categoryCode=SILHOUETTE"), 200).get("categories").get(0).get("tags")
                .valueStream().filter(tag -> tag.get("code").asString().equals("MERMAID"))
                .findFirst().orElseThrow();
        long tagId = mermaid.get("tagId").asLong();

        var design = data(postJson("/designs", "{\"usage\":\"FITTING\",\"tagIds\":[%d]}".formatted(tagId)), 201);
        var saved = design.get("tags").get(0);
        assertThat(saved.get("tagId").asLong()).isEqualTo(tagId);
        assertThat(saved.get("categoryCode").asString()).isEqualTo("SILHOUETTE");
        assertThat(saved.get("label").asString()).isEqualTo(mermaid.get("label").asString());

        long fittingId = data(postJson("/me/fittings", "{\"shopName\":\"샵\",\"rating\":4,\"tagIds\":[%d]}"
                .formatted(tagId)), 201).get("fittingId").asLong();
        assertThat(db.queryForMap("SELECT category_code, tag_id FROM fitting_tags WHERE fitting_id = ?", fittingId))
                .containsEntry("category_code", "SILHOUETTE").containsEntry("tag_id", tagId);

        long jobId = data(postJson("/image-generation-jobs", "{\"inputDesignId\":%d,\"requestKey\":\"%s\"}"
                .formatted(design.get("designId").asLong(), UUID.randomUUID())), 202).get("jobId").asLong();
        verify(generator, timeout(10_000)).generate(contains("mermaid"));
        await().atMost(Duration.ofSeconds(10)).until(() -> db.queryForObject(
                "SELECT status IN ('SUCCEEDED', 'FAILED') FROM image_generation_jobs WHERE job_id = ?",
                Boolean.class, jobId));
    }
}
