package team.dresscode.domain.taste;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import team.dresscode.domain.taste.repository.TasteReportRepository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"springdoc.api-docs.enabled=true", "taste.openai.api-key=test-only"})
class TasteReportIntegrationTest {
    private static final String REVIEW = "반짝이는 장식이 좋았다";
    private static HttpServer server;

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry properties) throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        properties.add("taste.openai.base-url", () -> "http://127.0.0.1:" + server.getAddress().getPort() + "/v1");
    }

    @AfterAll
    static void stop() {
        server.stop(0);
    }

    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired WebApplicationContext context;
    @Autowired TasteReportRepository reports;
    private MockMvc mvc;
    private long owner;
    private final AtomicInteger calls = new AtomicInteger();
    private volatile JsonNode request;
    private volatile String quote = REVIEW;
    private volatile int responseCode = 200;
    private volatile CountDownLatch release = new CountDownLatch(0);

    @BeforeEach
    void setup() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        String subject = UUID.randomUUID().toString();
        db.update("INSERT INTO users(auth_subject, nickname) VALUES (?, '테스트')", subject);
        owner = db.queryForObject("SELECT user_id FROM users WHERE auth_subject = ?", Long.class, subject);
        server.createContext("/v1/responses", exchange -> {
            try (exchange) {
                request = json.readTree(exchange.getRequestBody().readAllBytes());
                calls.incrementAndGet();
                try {
                    release.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                var result = Map.of("likedTags", quote.isEmpty() ? List.of() : List.of("비즈"), "dislikedTags", List.of(),
                        "translations", quote.isEmpty() ? List.of() : List.of(Map.of("original", quote, "term", "비즈 장식")),
                        "requestSentence", quote.isEmpty() ? "여러 스타일을 비교해 보고 싶어요." : "비즈 장식이 있는 드레스를 보여 주세요.");
                var part = Map.of("type", "output_text", "text", json.writeValueAsString(result));
                var message = Map.of("type", "message", "content", List.of(part));
                byte[] bytes = json.writeValueAsBytes(Map.of("status", "completed", "output", List.of(message)));
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(responseCode, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
    }

    @AfterEach
    void clean() {
        release.countDown();
        server.removeContext("/v1/responses");
        db.update("DELETE FROM fitting_records WHERE user_id = ?", owner);
        db.update("DELETE FROM users WHERE user_id = ?", owner);
    }

    private void fitting(String text) {
        db.update("""
                INSERT INTO fitting_records(user_id, dress_no, shop_name, rating, liked_text)
                VALUES (?, 1, '개인 샵', 5, ?)
                """, owner, text);
    }

    private ResultActions submit() throws Exception {
        return mvc.perform(post("/taste-reports").with(user(Long.toString(owner))).with(csrf()));
    }

    private ResultActions read(Object id) throws Exception {
        return mvc.perform(get("/taste-reports/{id}", id).with(user(Long.toString(owner))));
    }

    @Test
    void latestKeepsPreviousSuccessUntilAnotherAnalysisSucceeds() throws Exception {
        read("latest").andExpect(status().isOk()).andExpect(jsonPath("$.code").value("COMMON200"))
                .andExpect(jsonPath("$.data").value(nullValue()));
        fitting(REVIEW);
        long first = accepted();
        finished(first, "SUCCEEDED");
        read(first).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.data.recordCount").value(1))
                .andExpect(jsonPath("$.data.result.likedTags[0]").value("비즈"))
                .andExpect(jsonPath("$.data.result.dislikedTags").isArray())
                .andExpect(jsonPath("$.data.result.translations[0].original").value(REVIEW))
                .andExpect(jsonPath("$.data.result.translations[0].term").value("비즈 장식"))
                .andExpect(jsonPath("$.data.result.requestSentence").value("비즈 장식이 있는 드레스를 보여 주세요."));

        long next = reports.insert(owner, 2);
        for (String state : List.of("PENDING", "RUNNING", "FAILED")) {
            if (state.equals("RUNNING")) {
                reports.start(next);
            } else if (state.equals("FAILED")) {
                reports.fail(next);
            }
            read(next).andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value(state))
                    .andExpect(jsonPath("$.data.recordCount").value(2))
                    .andExpect(jsonPath("$.data.result").value(nullValue()));
            read("latest").andExpect(status().isOk()).andExpect(jsonPath("$.data.reportId").value(first))
                    .andExpect(jsonPath("$.data.result.translations[0].original").value(REVIEW));
        }

        quote = "";
        long retry = accepted();
        finished(retry, "SUCCEEDED");
        read("latest").andExpect(status().isOk()).andExpect(jsonPath("$.data.reportId").value(retry))
                .andExpect(jsonPath("$.data.result.requestSentence").value("여러 스타일을 비교해 보고 싶어요."));
    }

    @Test
    void readsRequireLoginAndHideOtherMembersReports() throws Exception {
        for (String id : List.of("latest", "1")) {
            mvc.perform(get("/taste-reports/{id}", id)).andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("AUTH401"));
        }
        read("invalid").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMMON400"));
        fitting(REVIEW);
        long first = accepted();
        finished(first, "SUCCEEDED");
        String subject = UUID.randomUUID().toString();
        db.update("INSERT INTO users(auth_subject, nickname) VALUES (?, '다른 회원')", subject);
        long other = db.queryForObject("SELECT user_id FROM users WHERE auth_subject = ?", Long.class, subject);
        try {
            var account = user(Long.toString(other));
            mvc.perform(get("/taste-reports/latest").with(account)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data").value(nullValue()));
            for (long id : List.of(first, -1L)) {
                mvc.perform(get("/taste-reports/{id}", id).with(account)).andExpect(status().isNotFound())
                        .andExpect(jsonPath("$.code").value("TASTE404")).andExpect(jsonPath("$.data").value(nullValue()));
            }
        } finally {
            db.update("DELETE FROM users WHERE user_id = ?", other);
        }
    }

    @Test
    void documentsReportQueriesAndResults() throws Exception {
        var docs = MockMvcBuilders.webAppContextSetup(context).build().perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.version").value(context.getEnvironment()
                        .getProperty("api.docs.revision", "working-tree")))
                .andExpect(jsonPath("$.components.schemas.ReportView.properties.reportId.format").value("int64"))
                .andExpect(jsonPath("$.components.schemas.ReportView.properties.status.enum.length()").value(4))
                .andExpect(jsonPath("$.components.schemas.ReportView.properties.recordCount.type").value("integer"))
                .andExpect(jsonPath("$.components.schemas.ReportView.properties.result['$ref']").value("#/components/schemas/Result"))
                .andExpect(jsonPath("$.components.schemas.Result.properties.likedTags.items.type").value("string"))
                .andExpect(jsonPath("$.components.schemas.Result.properties.dislikedTags.items.type").value("string"))
                .andExpect(jsonPath("$.components.schemas.Result.properties.translations.items['$ref']")
                        .value("#/components/schemas/Translation"))
                .andExpect(jsonPath("$.components.schemas.Translation.properties.original.type").value("string"))
                .andExpect(jsonPath("$.components.schemas.Translation.properties.term.type").value("string"))
                .andExpect(jsonPath("$.components.schemas.Result.properties.requestSentence.type").value("string"));
        for (String id : List.of("latest", "{reportId}")) {
            String path = "$.paths['/taste-reports/" + id + "'].get";
            docs.andExpect(jsonPath(path + ".responses['200'].content").exists())
                    .andExpect(jsonPath(path + ".responses['401'].content").exists());
        }
        docs.andExpect(jsonPath("$.paths['/taste-reports/{reportId}'].get.responses['404'].content").exists())
                .andExpect(jsonPath("$.paths['/taste-reports/{reportId}'].get.responses['400'].content").exists());
    }

    private long accepted() throws Exception {
        var response = submit().andExpect(status().isAccepted())
                .andExpect(jsonPath("$.code").value("COMMON202"))
                .andExpect(jsonPath("$.message").value("리포트 생성을 시작했습니다."))
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.reportId").isNumber()).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray()).at("/data/reportId").asLong();
    }

    private void finished(long id, String status) {
        await().atMost(Duration.ofSeconds(10)).until(() -> db.queryForObject("""
                SELECT COUNT(*) FROM taste_reports WHERE report_id = ? AND user_id = ? AND status = ?
                AND finished_at IS NOT NULL
                """, Integer.class, id, owner, status) == 1);
    }

    @Test
    void requiresLoginAndAtLeastOneFittingAndDocumentsTheContract() throws Exception {
        mvc.perform(post("/taste-reports").with(csrf())).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH401"));
        submit().andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TASTE4002"));
        assertThat(calls.get()).isZero();
        var docs = MockMvcBuilders.webAppContextSetup(context).build().perform(get("/v3/api-docs"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.info.version").isNotEmpty())
                .andExpect(jsonPath("$.paths['/taste-reports'].post.requestBody").doesNotExist())
                .andExpect(jsonPath("$.components.schemas.ReportAccepted.properties.reportId.format").value("int64"))
                .andExpect(jsonPath("$.components.schemas.ReportAccepted.properties.status.enum[0]").value("PENDING"));
        for (int code : List.of(202, 400, 401, 409)) {
            docs.andExpect(jsonPath("$.paths['/taste-reports'].post.responses['" + code + "'].content").exists());
        }
    }

    @Test
    void preservesSnapshotAndLastSuccessAcrossFailureAndRetry() throws Exception {
        fitting(REVIEW);
        db.update("""
                INSERT INTO fitting_tags(fitting_id, category_code, tag_id)
                SELECT fitting_id, 'SILHOUETTE', 11 FROM fitting_records WHERE user_id = ?
                """, owner);
        db.update("INSERT INTO user_halls(user_id, mood, size, name) VALUES (?, 'BRIGHT','SMALL','개인 홀')", owner);
        long id = accepted();
        db.update("UPDATE fitting_records SET liked_text = NULL WHERE user_id = ?", owner);
        finished(id, "SUCCEEDED");
        assertThat(request.path("store").asBoolean()).isFalse();
        assertThat(request.at("/text/format/strict").asBoolean()).isTrue();
        var input = json.readTree(request.path("input").asString());
        assertThat(input.at("/fittings/0/likedText").asString()).isEqualTo(REVIEW);
        assertThat(input.at("/fittings/0/tags/0").asString()).isEqualTo("A라인");
        assertThat(input.at("/fittings/0/rating").asInt()).isEqualTo(5);
        assertThat(input.at("/hall/mood").asString()).isEqualTo("BRIGHT");
        assertThat(input.toString()).doesNotContain("개인 샵", "개인 홀", "userId");
        String select = "SELECT result_json FROM taste_reports WHERE report_id = ? AND record_count = 1";
        var original = db.queryForObject(select, String.class, id);
        var data = json.readTree(original);
        assertThat(data.at("/translations/0/original").asString()).isEqualTo(REVIEW);
        assertThat(data.at("/translations/0/term").asString()).contains("비즈");
        assertThat(data.path("requestSentence").asString()).contains("비즈");

        responseCode = 503;
        finished(accepted(), "FAILED");
        assertThat(db.queryForObject(select, String.class, id)).isEqualTo(original);
        responseCode = 200;
        quote = "";
        db.update("DELETE FROM user_halls WHERE user_id = ?", owner);
        finished(accepted(), "SUCCEEDED");
    }

    @Test
    void dropsOnlyWordsMissingFromReviews() throws Exception {
        // 평가 글 없이 태그만 고르면 AI가 태그를 내가 쓴 말로 돌려주기도 한다.
        fitting(null);
        quote = "A라인";
        long id = accepted();
        finished(id, "SUCCEEDED");
        read(id).andExpect(jsonPath("$.data.result.translations").isEmpty())
                .andExpect(jsonPath("$.data.result.likedTags[0]").value("비즈"))
                .andExpect(jsonPath("$.data.result.requestSentence").value("비즈 장식이 있는 드레스를 보여 주세요."));
    }

    @Test
    void anotherMembersFittingAndPendingReportDoNotAffectMyRequest() throws Exception {
        String subject = UUID.randomUUID().toString();
        db.update("INSERT INTO users(auth_subject, nickname) VALUES (?, '다른 회원')", subject);
        long other = db.queryForObject("SELECT user_id FROM users WHERE auth_subject = ?", Long.class, subject);
        try {
            db.update("""
                    INSERT INTO fitting_records(user_id, dress_no, shop_name, rating, disliked_text)
                    VALUES (?, 1, '샵', 2, '다른 회원의 글')
                    """, other);
            reports.insert(other, 1);
            submit().andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TASTE4002"));
            fitting(null);
            quote = "";
            finished(accepted(), "SUCCEEDED");
            assertThat(request.path("input").asString()).doesNotContain("다른 회원의 글");
            assertThat(reports.active(other)).isTrue();
        } finally {
            db.update("DELETE FROM fitting_records WHERE user_id = ?", other);
            db.update("DELETE FROM users WHERE user_id = ?", other);
        }
    }

    @Test
    void concurrentRequestsRunOnlyOnce() throws Exception {
        fitting(null);
        quote = "";
        release = new CountDownLatch(1);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var responses = java.util.stream.IntStream.range(0, 2).mapToObj(i -> pool.submit(() -> {
                start.await();
                return submit().andReturn().getResponse();
            })).toList();
            start.countDown();
            var a = responses.get(0).get(5, TimeUnit.SECONDS);
            var b = responses.get(1).get(5, TimeUnit.SECONDS);
            assertThat(List.of(a.getStatus(), b.getStatus())).containsExactlyInAnyOrder(202, 409);
            assertThat((a.getStatus() == 409 ? a : b).getContentAsString(StandardCharsets.UTF_8)).contains("TASTE409");
            await().until(() -> calls.get() == 1);
            long id = db.queryForObject("SELECT report_id FROM taste_reports WHERE user_id = ? AND status = 'RUNNING'",
                    Long.class, owner);
            release.countDown();
            finished(id, "SUCCEEDED");
            assertThat(calls.get()).isOne();
        }
    }

    @Test
    void interruptedJobsAndDeletedOwnersCannotReceiveLateResults() {
        long id = reports.insert(owner, 1);
        assertThat(reports.start(id)).isTrue();
        reports.interruptUnfinished();
        reports.succeed(id, "{}");
        finished(id, "FAILED");
        long next = reports.insert(owner, 1);
        assertThat(reports.start(next)).isTrue();
        db.update("DELETE FROM users WHERE user_id = ?", owner);
        reports.succeed(next, "{}");
        assertThat(db.queryForList("SELECT report_id FROM taste_reports WHERE user_id = ?", owner)).isEmpty();
    }
}
