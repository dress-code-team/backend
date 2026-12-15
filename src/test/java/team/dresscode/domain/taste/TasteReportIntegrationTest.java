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

        // 이전 평가를 그대로 돌려줘도 현재 입력에는 없으므로 실패해야 한다.
        finished(accepted(), "FAILED");
        responseCode = 503;
        finished(accepted(), "FAILED");
        assertThat(db.queryForObject(select, String.class, id)).isEqualTo(original);
        responseCode = 200;
        quote = "";
        db.update("DELETE FROM user_halls WHERE user_id = ?", owner);
        finished(accepted(), "SUCCEEDED");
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
