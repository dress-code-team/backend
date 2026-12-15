package team.dresscode.domain.member.controller;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import team.dresscode.common.storage.ImageStorage;
import team.dresscode.domain.auth.service.AccessTokenService;
import team.dresscode.domain.design.service.ImageGenerator;
import team.dresscode.domain.design.service.ImageGenerator.GeneratedImage;
import team.dresscode.domain.tour.service.FittingFileCleanup;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.timeout;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 생성 작업이 다른 스레드에서 돌아 테스트 트랜잭션으로 묶지 않는다. */
@SpringBootTest(properties = {"storage.local.dir=build/test-storage-withdrawal", "springdoc.api-docs.enabled=true"})
class WithdrawalApiTest {
    private static final Path ROOT = Path.of("build/test-storage-withdrawal");
    private static final byte[] PNG = java.util.Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGNgYGAAAAAEAAH2FzhVAAAAAElFTkSuQmCC");

    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired AccessTokenService accessTokens;
    @Autowired FittingFileCleanup cleanup;
    @Autowired TransactionTemplate transaction;
    @MockitoSpyBean ImageStorage storage;
    @MockitoBean ImageGenerator generator;
    MockMvc mvc;
    final List<Long> members = new ArrayList<>();

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        when(generator.generate(anyString())).thenReturn(new GeneratedImage(new byte[] {'R'}, "webp"));
    }

    @AfterEach
    void clean() {
        for (long member : members) {
            db.update("DELETE FROM fitting_photos WHERE user_id = ?", member);
            db.update("DELETE FROM fitting_records WHERE user_id = ?", member);
            db.update("DELETE FROM users WHERE user_id = ?", member);
        }
        db.update("DELETE FROM fitting_file_cleanup");
    }

    /** 회원이 가질 수 있는 데이터를 한 건 이상씩 만든다. */
    private record Member(long id, String token, List<String> files, long input, long job) {}

    private Member member() throws Exception {
        var subject = UUID.randomUUID().toString();
        db.update("INSERT INTO users (auth_subject, nickname) VALUES (?, '테스트')", subject);
        long id = db.queryForObject("SELECT user_id FROM users WHERE auth_subject = ?", Long.class, subject);
        members.add(id);
        var token = "Bearer " + accessTokens.issue(id, null);
        db.update("INSERT INTO auth_sessions (user_id, refresh_digest, expires_at) VALUES (?, ?, '2030-01-01')",
                id, subject.replace("-", "") + subject.replace("-", ""));
        db.update("INSERT INTO user_halls (user_id, mood, size) VALUES (?, 'BRIGHT', 'SMALL')", id);
        long curated = db.queryForObject("SELECT MIN(design_id) FROM dress_designs WHERE kind = 'CURATED'", Long.class);
        db.update("INSERT INTO taste_feedback (user_id, design_id, preference) VALUES (?, ?, 'LIKE')", id, curated);

        long input = input(token);
        long job = generate(token, input);
        await().atMost(Duration.ofSeconds(10)).until(() -> "SUCCEEDED".equals(jobStatus(job)));
        var files = new ArrayList<>(db.queryForList(
                "SELECT image_key FROM dress_designs WHERE user_id = ? AND image_key IS NOT NULL", String.class, id));
        long reference = db.queryForObject("SELECT result_design_id FROM image_generation_jobs WHERE job_id = ?",
                Long.class, job);

        var attached = storage.save("fittings", "jpg", new byte[] {1});
        var unattached = storage.save("fittings", "jpg", new byte[] {2});
        for (var key : List.of(attached, unattached)) {
            db.update("INSERT INTO fitting_photos (user_id, storage_key) VALUES (?, ?)", id, key);
            files.add(key);
        }
        long photo = db.queryForObject("SELECT media_id FROM fitting_photos WHERE storage_key = ?", Long.class, attached);
        mvc.perform(post("/me/fittings").header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"shopName\":\"가\",\"rating\":5,\"tagIds\":[11],\"designId\":%d,\"photoMediaIds\":[%d]}"
                                .formatted(reference, photo)))
                .andExpect(status().isCreated());
        return new Member(id, token, files, input, job);
    }

    private long input(String token) throws Exception {
        return data(mvc.perform(post("/designs").header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                .content("{\"usage\":\"FITTING\",\"tagIds\":[11]}")).andExpect(status().isCreated()), "designId");
    }

    private long generate(String token, long input) throws Exception {
        return data(mvc.perform(post("/image-generation-jobs").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"inputDesignId\":%d,\"requestKey\":\"%s\"}".formatted(input, UUID.randomUUID())))
                .andExpect(status().isAccepted()), "jobId");
    }

    private long data(ResultActions result, String field) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString()).at("/data/" + field).asLong();
    }

    private String jobStatus(long job) {
        return db.queryForObject("SELECT status FROM image_generation_jobs WHERE job_id = ?", String.class, job);
    }

    private ResultActions withdraw(String token) throws Exception {
        return mvc.perform(delete("/me").header("Authorization", token));
    }

    /** 회원별 행 수. 0이 아닌 값이 있는지로 남은 데이터를 확인한다. */
    private List<Integer> rows(Member member) {
        var counts = new ArrayList<Integer>();
        for (var table : List.of("users", "auth_sessions", "user_halls", "taste_feedback", "dress_designs",
                "image_generation_jobs", "fitting_records", "fitting_photos")) {
            counts.add(db.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE user_id = ?", Integer.class, member.id()));
        }
        counts.add(db.queryForObject("SELECT COUNT(*) FROM design_tags WHERE design_id = ?", Integer.class, member.input()));
        counts.add(db.queryForObject("SELECT COUNT(*) FROM image_generation_job_request_keys WHERE job_id = ?",
                Integer.class, member.job()));
        return counts;
    }

    private int curatedImages() {
        return db.queryForObject("SELECT COUNT(*) FROM dress_designs WHERE kind = 'CURATED'", Integer.class);
    }

    @Test
    void removesOnlyTheMembersDataAndFiles() throws Exception {
        var leaving = member();
        var staying = member();
        var before = rows(staying);
        int curated = curatedImages();
        assertThat(leaving.files()).hasSize(3).allMatch(key -> Files.exists(ROOT.resolve(key)));

        withdraw(leaving.token()).andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("COMMON200"))
                .andExpect(jsonPath("$.message").value("탈퇴했습니다."))
                .andExpect(jsonPath("$.data").value(org.hamcrest.Matchers.nullValue()));

        assertThat(rows(leaving)).containsOnly(0);
        assertThat(leaving.files()).noneMatch(key -> Files.exists(ROOT.resolve(key)));
        assertThat(db.queryForObject("SELECT COUNT(*) FROM fitting_file_cleanup", Integer.class)).isZero();
        assertThat(rows(staying)).isEqualTo(before);
        assertThat(staying.files()).allMatch(key -> Files.exists(ROOT.resolve(key)));
        assertThat(curatedImages()).isEqualTo(curated);
    }

    @Test
    void rejectsTokenOfWithdrawnMember() throws Exception {
        var leaving = member();
        withdraw(leaving.token()).andExpect(status().isOk());

        for (var request : List.of(get("/me"), delete("/me"), get("/me/fittings"))) {
            mvc.perform(request.header("Authorization", leaving.token())).andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("AUTH4012"));
        }
        mvc.perform(delete("/me")).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH401"));
    }

    @Test
    void retriesFileThatCouldNotBeDeleted() throws Exception {
        var leaving = member();
        var key = leaving.files().getFirst();
        doReturn(false).when(storage).tryDelete(key);

        withdraw(leaving.token()).andExpect(status().isOk());
        assertThat(rows(leaving)).containsOnly(0);
        assertThat(db.queryForList("SELECT storage_key FROM fitting_file_cleanup", String.class)).containsExactly(key);

        reset(storage);
        db.update("UPDATE fitting_file_cleanup SET retry_at = CURRENT_TIMESTAMP(6)");
        cleanup.runBatch();
        assertThat(Files.exists(ROOT.resolve(key))).isFalse();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM fitting_file_cleanup", Integer.class)).isZero();
    }

    @Test
    void discardsImageFinishedAfterWithdrawal() throws Exception {
        var leaving = member();
        var started = new CountDownLatch(1);
        var finish = new CountDownLatch(1);
        when(generator.generate(anyString())).thenAnswer(call -> {
            started.countDown();
            finish.await(10, TimeUnit.SECONDS);
            return new GeneratedImage(new byte[] {'R'}, "webp");
        });
        long job = generate(leaving.token(), leaving.input());
        assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();
        reset(storage);

        withdraw(leaving.token()).andExpect(status().isOk());
        finish.countDown();

        // 늦게 저장한 결과 파일은 작업이 지워진 것을 확인한 뒤 바로 지운다.
        var key = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(storage, timeout(10_000)).delete(key.capture());
        assertThat(key.getValue()).startsWith("designs/");
        assertThat(Files.exists(ROOT.resolve(key.getValue()))).isFalse();
        assertThat(rows(leaving)).containsOnly(0);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM image_generation_jobs WHERE job_id = ?", Integer.class, job))
                .isZero();
    }

    /** 탈퇴가 회원 행을 잠근 동안 들어온 저장은 기다렸다가, 탈퇴가 끝나면 아무것도 남기지 않는다. */
    @Test
    void uploadAndGenerationWaitForWithdrawal() throws Exception {
        var leaving = member();
        var started = new CountDownLatch(1);
        var finish = new CountDownLatch(1);
        when(generator.generate(anyString())).thenAnswer(call -> {
            started.countDown();
            finish.await(10, TimeUnit.SECONDS);
            return new GeneratedImage(new byte[] {'R'}, "webp");
        });
        generate(leaving.token(), leaving.input());
        assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();
        reset(storage);

        var executor = Executors.newSingleThreadExecutor();
        try {
            var upload = transaction.execute(status -> {
                db.queryForList("SELECT user_id FROM users WHERE user_id = ? FOR UPDATE", leaving.id());
                var pending = executor.submit(() -> mvc.perform(multipart("/media")
                        .file(new MockMultipartFile("file", "a.png", "image/png", PNG))
                        .header("Authorization", leaving.token())).andReturn().getResponse().getStatus());
                finish.countDown();
                // 업로드와 생성 완료 모두 파일은 저장했지만 잠금 때문에 끝내지 못한다.
                verify(storage, timeout(10_000).times(2)).save(anyString(), anyString(), any());
                assertThatThrownBy(() -> pending.get(1, TimeUnit.SECONDS)).isInstanceOf(TimeoutException.class);
                db.update("DELETE FROM fitting_photos WHERE user_id = ?", leaving.id());
                db.update("DELETE FROM fitting_records WHERE user_id = ?", leaving.id());
                db.update("DELETE FROM users WHERE user_id = ?", leaving.id());
                return pending;
            });
            assertThat(upload.get(10, TimeUnit.SECONDS)).isEqualTo(401);
        } finally {
            executor.shutdownNow();
        }

        var deleted = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(storage, timeout(10_000).times(2)).delete(deleted.capture());
        assertThat(deleted.getAllValues()).noneMatch(key -> Files.exists(ROOT.resolve(key)));
        assertThat(rows(leaving)).containsOnly(0);
    }

    @Test
    void documentsWithdrawal() throws Exception {
        mvc.perform(get("/v3/api-docs").header("Authorization", member().token())).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/me'].delete.responses['200'].content").exists())
                .andExpect(jsonPath("$.paths['/me'].delete.responses['401']").exists());
    }
}
