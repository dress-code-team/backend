package team.dresscode.domain.design.controller;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import team.dresscode.domain.auth.service.AccessTokenService;
import team.dresscode.domain.design.service.ImageGenerationException;
import team.dresscode.domain.design.service.ImageGenerator;
import team.dresscode.domain.design.service.ImageGenerator.GeneratedImage;
import team.dresscode.domain.design.service.LatestBaseDesign;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 작업은 다른 스레드에서 처리되므로 테스트 트랜잭션으로 묶지 않고, 끝난 뒤 만든 행을 지운다. */
@SpringBootTest(properties = {"storage.local.dir=build/test-storage", "storage.public-base-url=http://test.local"})
class ImageGenerationJobControllerTest {
    private static final byte[] BYTES = {'R', 'I', 'F', 'F'};
    private static final GeneratedImage IMAGE = new GeneratedImage(BYTES, "webp");

    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired LatestBaseDesign latestBase;
    @Autowired AccessTokenService accessTokens;
    @MockitoBean ImageGenerator generator;
    MockMvc mvc;
    long user;
    long otherUser;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        user = createUser();
        otherUser = createUser();
        when(generator.generate(anyString())).thenReturn(IMAGE);
    }

    @AfterEach
    void clean() {
        // 작업은 디자인이나 회원을 지울 때 함께 지워진다.
        db.update("DELETE FROM dress_designs WHERE user_id IN (?, ?)", user, otherUser);
        db.update("DELETE FROM users WHERE user_id IN (?, ?)", user, otherUser);
    }

    private long createUser() {
        var subject = UUID.randomUUID().toString();
        db.update("INSERT INTO users (auth_subject, nickname) VALUES (?, '테스트')", subject);
        return db.queryForObject("SELECT user_id FROM users WHERE auth_subject = ?", Long.class, subject);
    }

    private String bearer() {
        return "Bearer " + accessTokens.issue(user, null);
    }

    private long builderInput(String usage, String tagIds) throws Exception {
        var body = mvc.perform(post("/designs").header("Authorization", bearer()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usage\": \"%s\", \"tagIds\": %s}".formatted(usage, tagIds)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return json.readTree(body).at("/data/designId").asLong();
    }

    private ResultActions request(long inputDesignId, String requestKey) throws Exception {
        return mvc.perform(post("/image-generation-jobs").header("Authorization", bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"inputDesignId\": %d, \"requestKey\": \"%s\"}".formatted(inputDesignId, requestKey)));
    }

    private MockHttpServletRequestBuilder getJob(long jobId) {
        return get("/image-generation-jobs/" + jobId).header("Authorization", bearer());
    }

    private long jobIdOf(ResultActions accepted) throws Exception {
        return json.readTree(accepted.andReturn().getResponse().getContentAsString()).at("/data/jobId").asLong();
    }

    private Map<String, Object> waitUntilFinished(long jobId) {
        await().atMost(Duration.ofSeconds(10)).until(() -> db.queryForObject(
                "SELECT status IN ('SUCCEEDED', 'FAILED') FROM image_generation_jobs WHERE job_id = ?",
                Boolean.class, jobId));
        return db.queryForMap("SELECT * FROM image_generation_jobs WHERE job_id = ?", jobId);
    }

    private static String key() {
        return UUID.randomUUID().toString();
    }

    @Test
    void acceptsRequestAndGeneratesImageInBackground() throws Exception {
        long input = builderInput("FITTING", "[11, 23]");

        var accepted = request(input, key())
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.code").value("COMMON202"))
                .andExpect(jsonPath("$.data.jobId").isNumber())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.inputDesignId").value(input));
        long jobId = jobIdOf(accepted);
        waitUntilFinished(jobId);

        var found = mvc.perform(getJob(jobId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("COMMON200"))
                .andExpect(jsonPath("$.data.status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.data.inputDesignId").value(input))
                .andExpect(jsonPath("$.data.resultDesign.designId").isNumber())
                .andExpect(jsonPath("$.data.resultDesign.kind").value("GENERATED"))
                .andExpect(jsonPath("$.data.errorCode").value((Object) null))
                .andExpect(jsonPath("$.data.finishedAt").isNotEmpty())
                .andReturn().getResponse().getContentAsString();

        // 프롬프트에는 고른 속성이 들어간다.
        verify(generator).generate(contains("A-line"));
        // 결과는 입력과 같은 사용자, 같은 용도의 GENERATED 디자인이고 이미지 주소로 파일을 읽을 수 있다.
        var data = json.readTree(found).at("/data");
        var result = db.queryForMap("SELECT user_id, kind, usage_type, image_key FROM dress_designs WHERE design_id = ?",
                data.at("/resultDesign/designId").asLong());
        assertThat(result).containsEntry("user_id", user).containsEntry("kind", "GENERATED")
                .containsEntry("usage_type", "FITTING");
        var imageUrl = data.at("/resultDesign/imageUrl").asString();
        assertThat(imageUrl).isEqualTo("http://test.local/files/" + result.get("image_key"));
        assertThat(Files.readAllBytes(Path.of("build/test-storage", (String) result.get("image_key")))).isEqualTo(BYTES);
        // 이미지 파일은 <img>로 읽으므로 토큰 없이 열린다.
        assertThat(imageUrl).endsWith(".webp");
        assertThat(mvc.perform(get(imageUrl.substring("http://test.local".length())))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/webp"))
                // 주소가 바뀌지 않는 파일이라 브라우저가 다시 내려받지 않게 한다.
                .andExpect(header().string("Cache-Control", "max-age=31536000, public, immutable"))
                .andReturn().getResponse().getContentAsByteArray()).isEqualTo(BYTES);
        assertThat(data.at("/finishedAt").asString()).endsWith("+09:00");
    }

    @Test
    void returnsExistingJobForSameRequestKey() throws Exception {
        long input = builderInput("BASE", "[11]");
        var requestKey = key();
        long jobId = jobIdOf(request(input, requestKey).andExpect(status().isAccepted()));
        waitUntilFinished(jobId);

        request(input, requestKey)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("COMMON200"))
                .andExpect(jsonPath("$.data.jobId").value(jobId))
                .andExpect(jsonPath("$.data.status").value("SUCCEEDED"));

        verify(generator, times(1)).generate(anyString());
        assertThat(db.queryForObject("SELECT COUNT(*) FROM image_generation_jobs WHERE user_id = ?", Integer.class, user))
                .isEqualTo(1);
    }

    @Test
    void reusesJobInProgressForSameInput() throws Exception {
        var release = new CountDownLatch(1);
        when(generator.generate(anyString())).thenAnswer(call -> {
            release.await(10, TimeUnit.SECONDS);
            return IMAGE;
        });
        long input = builderInput("BASE", "[11]");
        long other = builderInput("BASE", "[12]");
        try {
            long first = jobIdOf(request(input, key()).andExpect(status().isAccepted()));

            // 만드는 중에 새 requestKey로 다시 눌러도 같은 작업을 돌려준다.
            var reuseKey = key();
            request(input, reuseKey)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value("COMMON200"))
                    .andExpect(jsonPath("$.data.jobId").value(first));
            // 다른 입력은 따로 만든다.
            long second = jobIdOf(request(other, key()).andExpect(status().isAccepted()));
            assertThat(second).isNotEqualTo(first);

            release.countDown();
            waitUntilFinished(first);
            waitUntilFinished(second);
            verify(generator, times(2)).generate(anyString());

            // 작업을 돌려받았던 키를 끝난 뒤에 다시 보내도 새로 만들지 않고 그 작업을 돌려준다.
            // (reuseKey는 위에서 만드는 중에 보낸 키)
            request(input, reuseKey)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.jobId").value(first))
                    .andExpect(jsonPath("$.data.status").value("SUCCEEDED"));
            verify(generator, times(2)).generate(anyString());

            // 끝난 뒤의 다시 만들기는 새 작업이다.
            long again = jobIdOf(request(input, key()).andExpect(status().isAccepted()));
            assertThat(again).isNotEqualTo(first);
            waitUntilFinished(again);
        } finally {
            release.countDown();
        }
    }

    /** 같은 입력에 서로 다른 requestKey가 정확히 동시에 들어와도 작업은 하나만 생긴다. */
    @Test
    void createsOneJobWhenDifferentKeysArriveAtTheSameTime() throws Exception {
        var release = new CountDownLatch(1);
        when(generator.generate(anyString())).thenAnswer(call -> {
            release.await(20, TimeUnit.SECONDS);
            return IMAGE;
        });
        long input = builderInput("BASE", "[11]");
        var token = bearer();
        int clients = 12;
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(clients);
        try {
            var calls = new ArrayList<Future<Integer>>();
            for (int i = 0; i < clients; i++) {
                calls.add(pool.submit(() -> {
                    start.await();
                    return mvc.perform(post("/image-generation-jobs").header("Authorization", token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"inputDesignId\": %d, \"requestKey\": \"%s\"}".formatted(input, key())))
                            .andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            var statuses = new ArrayList<Integer>();
            for (var call : calls) {
                statuses.add(call.get(20, TimeUnit.SECONDS));
            }

            assertThat(statuses).containsOnly(200, 202);
            assertThat(statuses.stream().filter(status -> status == 202)).hasSize(1);
            assertThat(count("image_generation_jobs WHERE input_design_id = ?", input)).isEqualTo(1);
            release.countDown();
            waitUntilFinished(db.queryForObject(
                    "SELECT job_id FROM image_generation_jobs WHERE input_design_id = ?", Long.class, input));
            verify(generator, times(1)).generate(anyString());
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    void rejectsSameRequestKeyForDifferentInput() throws Exception {
        long first = builderInput("BASE", "[11]");
        long second = builderInput("BASE", "[13]");
        var requestKey = key();
        waitUntilFinished(jobIdOf(request(first, requestKey).andExpect(status().isAccepted())));

        request(second, requestKey)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON400"));
    }

    @Test
    void recordsFailureAndAllowsRetryWithNewRequestKey() throws Exception {
        when(generator.generate(anyString()))
                .thenThrow(new ImageGenerationException(ImageGenerationException.CONTENT_REJECTED, "blocked", null))
                .thenReturn(IMAGE);
        long input = builderInput("BASE", "[11]");

        long failed = jobIdOf(request(input, key()).andExpect(status().isAccepted()));
        waitUntilFinished(failed);
        mvc.perform(getJob(failed))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("FAILED"))
                .andExpect(jsonPath("$.data.errorCode").value("CONTENT_REJECTED"))
                .andExpect(jsonPath("$.data.resultDesign").value((Object) null))
                .andExpect(jsonPath("$.data.finishedAt").isNotEmpty());

        long retried = jobIdOf(request(input, key()).andExpect(status().isAccepted()));
        assertThat(retried).isNotEqualTo(failed);
        assertThat(waitUntilFinished(retried)).containsEntry("status", "SUCCEEDED");
    }

    @Test
    void reportsUnexpectedErrorAsGenerationFailed() throws Exception {
        when(generator.generate(anyString())).thenThrow(new IllegalStateException("boom"));
        long input = builderInput("BASE", "[11]");

        var job = waitUntilFinished(jobIdOf(request(input, key()).andExpect(status().isAccepted())));

        assertThat(job).containsEntry("status", "FAILED").containsEntry("error_code", "GENERATION_FAILED");
        assertThat(job.get("result_design_id")).isNull();
    }

    @Test
    void rejectsInputThatIsNotMyBuilderInput() throws Exception {
        long input = builderInput("BASE", "[11]");
        long jobId = jobIdOf(request(input, key()).andExpect(status().isAccepted()));
        long generated = ((Number) waitUntilFinished(jobId).get("result_design_id")).longValue();
        db.update("INSERT INTO dress_designs (user_id, kind, usage_type, free_text) VALUES (?, 'BUILDER_INPUT', 'BASE', 'x')",
                otherUser);
        long others = db.queryForObject("SELECT design_id FROM dress_designs WHERE user_id = ?", Long.class, otherUser);

        request(generated, key()).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("DESIGN4003"));
        request(others, key()).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("DESIGN404"));
        request(999_999_999L, key()).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("DESIGN404"));
        verify(generator, times(1)).generate(anyString());
    }

    @Test
    void rejectsMissingValuesWithMessageNamingTheField() throws Exception {
        long input = builderInput("BASE", "[11]");
        var cases = Map.of(
                "{\"requestKey\": \"k\"}", "inputDesignId는 필수입니다.",
                "{\"inputDesignId\": %d}".formatted(input), "requestKey는 필수입니다.",
                "{\"inputDesignId\": %d, \"requestKey\": \" \"}".formatted(input), "requestKey는 필수입니다.",
                "{\"inputDesignId\": %d, \"requestKey\": \"%s\"}".formatted(input, "k".repeat(101)),
                "requestKey는 100자 이내여야 합니다.");
        for (var body : cases.keySet()) {
            mvc.perform(post("/image-generation-jobs").header("Authorization", bearer())
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("COMMON400"))
                    .andExpect(jsonPath("$.message").value(cases.get(body)));
        }
        // 거절된 요청은 작업을 만들지 않는다.
        assertThat(db.queryForObject("SELECT COUNT(*) FROM image_generation_jobs WHERE user_id = ?", Integer.class, user))
                .isZero();
        verify(generator, times(0)).generate(anyString());
    }

    @Test
    void designsAndJobsAreRemovedWithTheirMember() throws Exception {
        long input = builderInput("BASE", "[11, 23]");
        var job = waitUntilFinished(jobIdOf(request(input, key()).andExpect(status().isAccepted())));
        // 지우기 전에 입력, 결과, 태그, 작업이 실제로 저장돼 있는지 먼저 확인한다.
        assertThat(job).containsEntry("status", "SUCCEEDED").containsEntry("user_id", user);
        long result = ((Number) job.get("result_design_id")).longValue();
        assertThat(count("dress_designs WHERE design_id IN (?, ?)", input, result)).isEqualTo(2);
        assertThat(count("design_tags WHERE design_id = ?", input)).isEqualTo(2);
        assertThat(count("image_generation_jobs WHERE user_id = ?", user)).isEqualTo(1);

        db.update("DELETE FROM users WHERE user_id = ?", user);

        assertThat(count("dress_designs WHERE design_id IN (?, ?)", input, result)).isZero();
        assertThat(count("design_tags WHERE design_id = ?", input)).isZero();
        assertThat(count("image_generation_jobs WHERE user_id = ?", user)).isZero();
    }

    private int count(String fromWhere, Object... args) {
        return db.queryForObject("SELECT COUNT(*) FROM " + fromWhere, Integer.class, args);
    }

    @Test
    void removesImageFileWhenJobDisappearsDuringGeneration() throws Exception {
        long input = builderInput("BASE", "[11]");
        var generated = new CountDownLatch(1);
        when(generator.generate(anyString())).thenAnswer(call -> {
            // 만드는 동안 입력 디자인이 지워지면 작업도 함께 지워진다.
            db.update("DELETE FROM dress_designs WHERE design_id = ?", input);
            generated.countDown();
            return IMAGE;
        });
        long before = storedFiles();

        request(input, key()).andExpect(status().isAccepted());
        assertThat(generated.await(10, TimeUnit.SECONDS)).isTrue();

        // 저장했던 파일이 지워져 파일 수가 그대로다.
        await().pollDelay(Duration.ofMillis(500)).atMost(Duration.ofSeconds(5))
                .until(() -> storedFiles() == before);
        assertThat(count("dress_designs WHERE user_id = ? AND kind = 'GENERATED'", user)).isZero();
    }

    private long storedFiles() throws Exception {
        var folder = Path.of("build/test-storage/designs");
        if (!Files.exists(folder)) {
            return 0;
        }
        try (var files = Files.list(folder)) {
            return files.count();
        }
    }

    @Test
    void failsJobThatHasBeenRunningTooLong() throws Exception {
        long input = builderInput("BASE", "[11]");
        // 처리하던 서버가 결과를 남기지 못하고 멈춘 작업.
        db.update("""
                INSERT INTO image_generation_jobs (user_id, input_design_id, request_key, status, created_at)
                VALUES (?, ?, 'stuck', 'RUNNING', NOW(6) - INTERVAL 1 HOUR)
                """, user, input);
        long stuck = db.queryForObject("SELECT job_id FROM image_generation_jobs WHERE request_key = 'stuck'", Long.class);
        // 방금 접수된 작업은 그대로 둔다.
        long fresh = builderInput("BASE", "[12]");
        db.update("""
                INSERT INTO image_generation_jobs (user_id, input_design_id, request_key, status)
                VALUES (?, ?, 'fresh', 'RUNNING')
                """, user, fresh);
        long running = db.queryForObject("SELECT job_id FROM image_generation_jobs WHERE request_key = 'fresh'", Long.class);

        mvc.perform(getJob(stuck))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("FAILED"))
                .andExpect(jsonPath("$.data.errorCode").value("INTERRUPTED"))
                .andExpect(jsonPath("$.data.finishedAt").isNotEmpty());
        mvc.perform(getJob(running))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("RUNNING"));
        assertThat(db.queryForObject("SELECT status FROM image_generation_jobs WHERE job_id = ?", String.class, stuck))
                .isEqualTo("FAILED");
    }

    @Test
    void stuckJobDoesNotBlockNewRequestForSameInput() throws Exception {
        long input = builderInput("BASE", "[11]");
        db.update("""
                INSERT INTO image_generation_jobs (user_id, input_design_id, request_key, status, created_at)
                VALUES (?, ?, 'stuck', 'PENDING', NOW(6) - INTERVAL 1 HOUR)
                """, user, input);
        long stuck = db.queryForObject("SELECT job_id FROM image_generation_jobs WHERE request_key = 'stuck'", Long.class);

        long created = jobIdOf(request(input, key()).andExpect(status().isAccepted()));

        assertThat(created).isNotEqualTo(stuck);
        assertThat(waitUntilFinished(created)).containsEntry("status", "SUCCEEDED");
        assertThat(db.queryForMap("SELECT status, error_code FROM image_generation_jobs WHERE job_id = ?", stuck))
                .containsEntry("status", "FAILED").containsEntry("error_code", "INTERRUPTED");
    }

    private long generateBase() throws Exception {
        long jobId = jobIdOf(request(builderInput("BASE", "[11]"), key()).andExpect(status().isAccepted()));
        waitUntilFinished(jobId);
        return jobId;
    }

    @Test
    void allowsFiveEditsAfterFirstBaseDesignThenRejects() throws Exception {
        long lastJob = 0;
        for (int remaining = 5; remaining >= 0; remaining--) {
            lastJob = generateBase();
            long result = db.queryForObject("SELECT result_design_id FROM image_generation_jobs WHERE job_id = ?",
                    Long.class, lastJob);
            mvc.perform(get("/designs/" + result).header("Authorization", bearer()))
                    .andExpect(jsonPath("$.data.remainingGenerations").value(remaining));
        }

        request(builderInput("BASE", "[11]"), key())
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("DESIGN429"));
        // 이미 접수된 요청을 다시 보내는 것은 새로 만들지 않으므로 막지 않는다.
        var sent = db.queryForMap("SELECT input_design_id, request_key FROM image_generation_jobs WHERE job_id = ?", lastJob);
        request(((Number) sent.get("input_design_id")).longValue(), (String) sent.get("request_key"))
                .andExpect(status().isOk());
        // 피팅 이미지는 세지 않는다.
        waitUntilFinished(jobIdOf(request(builderInput("FITTING", "[11]"), key()).andExpect(status().isAccepted())));
        verify(generator, times(7)).generate(anyString());
    }

    @Test
    void doesNotCountFailedFittingOrOtherMembersJobs() throws Exception {
        when(generator.generate(anyString())).thenThrow(
                new ImageGenerationException(ImageGenerationException.GENERATION_FAILED, "실패", null));
        for (int i = 0; i < 6; i++) {
            generateBase();
        }
        doReturn(IMAGE).when(generator).generate(anyString());
        waitUntilFinished(jobIdOf(request(builderInput("FITTING", "[11]"), key())));
        var me = user;
        user = otherUser;
        generateBase();
        user = me;

        long jobId = generateBase();
        long result = db.queryForObject("SELECT result_design_id FROM image_generation_jobs WHERE job_id = ?",
                Long.class, jobId);
        mvc.perform(get("/designs/" + result).header("Authorization", bearer()))
                .andExpect(jsonPath("$.data.remainingGenerations").value(5));
    }

    @Test
    void acceptsOnlyTheLastOneWhenDifferentInputsArriveAtTheSameTime() throws Exception {
        for (int i = 0; i < 5; i++) {
            generateBase();
        }
        int count = 6;
        var inputs = new ArrayList<Long>();
        for (int i = 0; i < count; i++) {
            inputs.add(builderInput("BASE", "[11]"));
        }
        var start = new CountDownLatch(1);
        var statuses = new ArrayList<Integer>();
        try (var pool = Executors.newFixedThreadPool(count)) {
            var sent = new ArrayList<Future<Integer>>();
            for (var input : inputs) {
                sent.add(pool.submit(() -> {
                    start.await();
                    return request(input, key()).andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            for (var one : sent) {
                statuses.add(one.get(20, TimeUnit.SECONDS));
            }
        }
        assertThat(statuses).containsOnly(202, 429).containsOnlyOnce(202);
        db.queryForList("SELECT job_id FROM image_generation_jobs WHERE user_id = ?", Long.class, user)
                .forEach(this::waitUntilFinished);
    }

    @Test
    void requiresLogin() throws Exception {
        mvc.perform(post("/image-generation-jobs").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"inputDesignId\": 1, \"requestKey\": \"k\"}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH401"));
        mvc.perform(get("/image-generation-jobs/1"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH401"));
    }

    @Test
    void hidesJobsOfOtherUsers() throws Exception {
        db.update("INSERT INTO dress_designs (user_id, kind, usage_type, free_text) VALUES (?, 'BUILDER_INPUT', 'BASE', 'x')",
                otherUser);
        long others = db.queryForObject("SELECT design_id FROM dress_designs WHERE user_id = ?", Long.class, otherUser);
        db.update("INSERT INTO image_generation_jobs (user_id, input_design_id, request_key, status) VALUES (?, ?, 'k', 'PENDING')",
                otherUser, others);
        long othersJob = db.queryForObject("SELECT job_id FROM image_generation_jobs WHERE user_id = ?", Long.class, otherUser);

        mvc.perform(getJob(othersJob))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("DESIGN404"));
        mvc.perform(getJob(999999999L))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("DESIGN404"));
    }

    @Test
    void latestBaseDesignFollowsLatestSucceededBaseJob() throws Exception {
        assertThat(latestBase.existsForUser(user)).isFalse();
        assertThat(latestBase.forUser(user)).isEmpty();

        // 빌더 입력만 있거나 FITTING 이미지만 성공했으면 기본 시안이 아니다.
        long fitting = builderInput("FITTING", "[13]");
        waitUntilFinished(jobIdOf(request(fitting, key())));
        long firstBase = builderInput("BASE", "[11, 23]");
        assertThat(latestBase.existsForUser(user)).isFalse();

        waitUntilFinished(jobIdOf(request(firstBase, key())));
        assertThat(latestBase.existsForUser(user)).isTrue();
        assertThat(latestBase.forUser(user)).containsOnly(Map.entry("SILHOUETTE", 11L), Map.entry("MATERIAL", 23L));

        // 다시 만들기가 실패하면 직전 성공본이 그대로 기본 시안이다.
        when(generator.generate(anyString())).thenThrow(new IllegalStateException("boom"));
        long failedBase = builderInput("BASE", "[13]");
        waitUntilFinished(jobIdOf(request(failedBase, key())));
        assertThat(latestBase.forUser(user)).containsOnly(Map.entry("SILHOUETTE", 11L), Map.entry("MATERIAL", 23L));

        // 새로 성공하면 그 입력이 기본 시안이 된다.
        doReturn(IMAGE).when(generator).generate(anyString());
        long secondBase = builderInput("BASE", "[12]");
        waitUntilFinished(jobIdOf(request(secondBase, key())));
        assertThat(latestBase.forUser(user)).containsOnly(Map.entry("SILHOUETTE", 12L));
    }

    private ResultActions requestWithBase(long inputDesignId, long baseDesignId) throws Exception {
        return mvc.perform(post("/image-generation-jobs").header("Authorization", bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"inputDesignId\": %d, \"requestKey\": \"%s\", \"baseDesignId\": %d}"
                        .formatted(inputDesignId, key(), baseDesignId)));
    }

    private long textInput(String freeText) throws Exception {
        var body = mvc.perform(post("/designs").header("Authorization", bearer()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usage\": \"BASE\", \"tagIds\": [11], \"freeText\": %s}".formatted(freeText)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return json.readTree(body).at("/data/designId").asLong();
    }

    private long generated(long input) throws Exception {
        long jobId = jobIdOf(request(input, key()).andExpect(status().isAccepted()));
        return ((Number) waitUntilFinished(jobId).get("result_design_id")).longValue();
    }

    @Test
    void editsBaseImageWhenBaseDesignIsGiven() throws Exception {
        long base = generated(textInput("null"));
        when(generator.edit(org.mockito.ArgumentMatchers.any(), anyString()))
                .thenReturn(new GeneratedImage(new byte[] {'N', 'E', 'W'}, "webp"));

        long jobId = jobIdOf(requestWithBase(textInput("\"허리에 리본\""), base).andExpect(status().isAccepted()));
        var job = waitUntilFinished(jobId);

        assertThat(job.get("status")).isEqualTo("SUCCEEDED");
        assertThat(((Number) job.get("base_design_id")).longValue()).isEqualTo(base);
        var sent = org.mockito.ArgumentCaptor.forClass(GeneratedImage.class);
        verify(generator).edit(sent.capture(), contains("허리에 리본"));
        assertThat(sent.getValue().content()).isEqualTo(BYTES);
        assertThat(sent.getValue().extension()).isEqualTo("webp");
        // 새로 그린 것은 바탕 그림을 만들 때 한 번뿐이다.
        verify(generator, times(1)).generate(anyString());
    }

    @Test
    void drawsFromScratchWhenThereIsNoTextToApply() throws Exception {
        long base = generated(textInput("null"));

        long jobId = jobIdOf(requestWithBase(textInput("null"), base).andExpect(status().isAccepted()));

        assertThat(waitUntilFinished(jobId).get("status")).isEqualTo("SUCCEEDED");
        verify(generator, times(2)).generate(anyString());
        verify(generator, org.mockito.Mockito.never()).edit(org.mockito.ArgumentMatchers.any(), anyString());
    }

    @Test
    void rejectsBaseThatIsNotMyGeneratedImageOfTheSameUsage() throws Exception {
        long input = textInput("\"허리에 리본\"");
        long fittingImage = generated(builderInput("FITTING", "[11]"));
        db.update("INSERT INTO dress_designs (user_id, kind, usage_type, image_key) VALUES (?, 'GENERATED', 'BASE', 'designs/x.webp')",
                otherUser);
        long others = db.queryForObject("SELECT MAX(design_id) FROM dress_designs WHERE user_id = ?", Long.class, otherUser);

        requestWithBase(input, others).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("DESIGN404"));
        requestWithBase(input, input).andExpect(status().isBadRequest());
        requestWithBase(input, fittingImage).andExpect(status().isBadRequest());
        assertThat(db.queryForObject("SELECT COUNT(*) FROM image_generation_jobs WHERE input_design_id = ?",
                Integer.class, input)).isZero();
    }
}
