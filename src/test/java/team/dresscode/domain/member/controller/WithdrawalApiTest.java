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
import team.dresscode.common.response.ApiException;
import team.dresscode.common.storage.ImageStorage;
import team.dresscode.domain.auth.service.AccessTokenService;
import team.dresscode.domain.design.repository.DesignUsage;
import team.dresscode.domain.design.service.DesignService;
import team.dresscode.domain.design.service.ImageGenerator;
import team.dresscode.domain.design.service.ImageGenerator.GeneratedImage;
import team.dresscode.domain.hall.service.HallService;
import team.dresscode.domain.taste.repository.Preference;
import team.dresscode.domain.taste.service.TasteFeedbackService;
import team.dresscode.domain.tour.service.FittingFileCleanup;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.timeout;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
    @Autowired HallService halls;
    @Autowired DesignService designs;
    @Autowired TasteFeedbackService feedbacks;
    @Autowired TransactionTemplate transaction;
    @MockitoSpyBean ImageStorage storage;
    @MockitoBean ImageGenerator generator;
    MockMvc mvc;
    final List<Long> members = new ArrayList<>();

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        when(generator.generate(anyString())).thenReturn(new GeneratedImage(new byte[] {'R'}, "webp"));
        // 다른 테스트 클래스가 남긴 대기열이 대기열 건수 확인에 섞이지 않게 한다.
        db.update("DELETE FROM fitting_file_cleanup");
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

    /** 탈퇴 때 지운 파일을 뺀, 그 뒤에 지우려 한 파일의 키. */
    private List<String> lateDeleteKeys(Member member) {
        return org.mockito.Mockito.mockingDetails(storage).getInvocations().stream()
                .filter(call -> call.getMethod().getName().equals("tryDelete"))
                .map(call -> (String) call.getArgument(0))
                .filter(key -> !member.files().contains(key))
                .distinct().toList();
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

    /** 사진도 디자인 파일도 없는 회원도 탈퇴할 수 있다. 지울 파일이 없으면 대기열에도 넣지 않는다. */
    @Test
    void memberWithoutAnyFilesCanWithdraw() throws Exception {
        var subject = UUID.randomUUID().toString();
        db.update("INSERT INTO users (auth_subject, nickname) VALUES (?, '빈회원')", subject);
        long id = db.queryForObject("SELECT user_id FROM users WHERE auth_subject = ?", Long.class, subject);
        members.add(id);
        var token = "Bearer " + accessTokens.issue(id, null);

        withdraw(token).andExpect(status().isOk()).andExpect(jsonPath("$.code").value("COMMON200"));

        assertThat(db.queryForObject("SELECT COUNT(*) FROM users WHERE user_id = ?", Integer.class, id)).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM fitting_file_cleanup", Integer.class)).isZero();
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

        // 늦게 저장한 결과 파일은 작업이 지워진 것을 확인한 뒤 바로 지운다. 탈퇴 때 지운 파일은 제외한다.
        await().atMost(Duration.ofSeconds(10)).until(() -> lateDeleteKeys(leaving).size() == 1);
        var key = lateDeleteKeys(leaving).getFirst();
        assertThat(key).startsWith("designs/");
        assertThat(Files.exists(ROOT.resolve(key))).isFalse();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM fitting_file_cleanup", Integer.class)).isZero();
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
        verify(storage, timeout(10_000).times(2)).tryDelete(deleted.capture());
        assertThat(deleted.getAllValues()).noneMatch(key -> Files.exists(ROOT.resolve(key)));
        assertThat(rows(leaving)).containsOnly(0);
    }

    /** 삭제에 실패한 파일은 대기열에 남아 다음 배치에서 지워진다. */
    private void assertQueuedThenCleaned(String prefix) {
        var queued = db.queryForList("SELECT storage_key FROM fitting_file_cleanup", String.class);
        assertThat(queued).hasSize(1);
        var key = queued.getFirst();
        assertThat(key).startsWith(prefix);
        assertThat(Files.exists(ROOT.resolve(key))).isTrue();

        reset(storage);
        cleanup.runBatch();
        assertThat(Files.exists(ROOT.resolve(key))).isFalse();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM fitting_file_cleanup", Integer.class)).isZero();
    }

    /** 탈퇴 때문에 기록하지 못한 업로드 파일을 못 지워도 대기열에 남아 나중에 지워진다. */
    @Test
    void queuesUploadedFileThatCouldNotBeDeletedAfterWithdrawal() throws Exception {
        var leaving = member();
        reset(storage);
        doReturn(false).when(storage).tryDelete(anyString());

        var executor = Executors.newSingleThreadExecutor();
        try {
            var upload = transaction.execute(status -> {
                db.queryForList("SELECT user_id FROM users WHERE user_id = ? FOR UPDATE", leaving.id());
                var pending = executor.submit(() -> mvc.perform(multipart("/media")
                        .file(new MockMultipartFile("file", "a.png", "image/png", PNG))
                        .header("Authorization", leaving.token())).andReturn().getResponse().getStatus());
                verify(storage, timeout(10_000)).save(anyString(), anyString(), any());
                db.update("DELETE FROM fitting_photos WHERE user_id = ?", leaving.id());
                db.update("DELETE FROM fitting_records WHERE user_id = ?", leaving.id());
                db.update("DELETE FROM users WHERE user_id = ?", leaving.id());
                return pending;
            });
            assertThat(upload.get(10, TimeUnit.SECONDS)).isEqualTo(401);
        } finally {
            executor.shutdownNow();
        }

        assertQueuedThenCleaned("fittings/");
    }

    /** 탈퇴 뒤에 끝난 생성 결과 파일을 못 지워도 대기열에 남아 나중에 지워진다. */
    @Test
    void queuesGeneratedFileThatCouldNotBeDeletedAfterWithdrawal() throws Exception {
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

        withdraw(leaving.token()).andExpect(status().isOk());
        assertThat(db.queryForObject("SELECT COUNT(*) FROM fitting_file_cleanup", Integer.class)).isZero();
        reset(storage);
        doReturn(false).when(storage).tryDelete(anyString());
        finish.countDown();

        await().atMost(Duration.ofSeconds(10))
                .until(() -> db.queryForObject("SELECT COUNT(*) FROM fitting_file_cleanup", Integer.class) == 1);
        assertQueuedThenCleaned("designs/");
        assertThat(rows(leaving)).containsOnly(0);
    }

    @Test
    void deleteOrEnqueueDoesNotQueueDeletedFileAndNeverThrows() throws Exception {
        var key = storage.save("fittings", "jpg", new byte[] {3});
        cleanup.deleteOrEnqueue(key);
        assertThat(Files.exists(ROOT.resolve(key))).isFalse();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM fitting_file_cleanup", Integer.class)).isZero();

        doThrow(new IllegalStateException("저장소 오류")).when(storage).tryDelete(anyString());
        var kept = storage.save("fittings", "jpg", new byte[] {4});
        cleanup.deleteOrEnqueue(kept);
        assertThat(db.queryForList("SELECT storage_key FROM fitting_file_cleanup", String.class)).containsExactly(kept);
        reset(storage);
        cleanup.runBatch();
        assertThat(Files.exists(ROOT.resolve(kept))).isFalse();
    }

    /** 인증을 통과한 뒤 탈퇴가 먼저 끝난 요청은 FK 위반 500이 아니라 401 AUTH4012다. */
    @Test
    void hallAndDesignSaveAfterWithdrawalAreUnauthorized() {
        long gone = db.queryForObject("SELECT COALESCE(MAX(user_id), 0) + 1000 FROM users", Long.class);
        for (Runnable save : List.<Runnable>of(
                () -> halls.save(gone, "BRIGHT", "SMALL", null),
                () -> designs.saveBuilderInput(gone, DesignUsage.FITTING, List.of(11L), null))) {
            assertThatThrownBy(save::run).isInstanceOfSatisfying(ApiException.class, e -> {
                assertThat(e.status().value()).isEqualTo(401);
                assertThat(e.code()).isEqualTo("AUTH4012");
            });
        }
        assertThat(db.queryForObject("SELECT COUNT(*) FROM user_halls WHERE user_id = ?", Integer.class, gone)).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dress_designs WHERE user_id = ?", Integer.class, gone)).isZero();
    }

    /** 탈퇴가 회원 행을 잠근 동안 들어온 홀·디자인 저장은 기다렸다가, 탈퇴가 끝나면 401을 받는다. */
    @Test
    void hallAndDesignSaveWaitForWithdrawal() throws Exception {
        var leaving = member();
        var executor = Executors.newFixedThreadPool(2);
        try {
            var saves = transaction.execute(status -> {
                db.queryForList("SELECT user_id FROM users WHERE user_id = ? FOR UPDATE", leaving.id());
                var hall = executor.submit(() -> mvc.perform(put("/me/hall").header("Authorization", leaving.token())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"mood\":\"BRIGHT\",\"size\":\"SMALL\"}"))
                        .andReturn().getResponse());
                var design = executor.submit(() -> mvc.perform(post("/designs").header("Authorization", leaving.token())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"usage\":\"FITTING\",\"tagIds\":[11]}"))
                        .andReturn().getResponse());
                assertThatThrownBy(() -> hall.get(1, TimeUnit.SECONDS)).isInstanceOf(TimeoutException.class);
                assertThatThrownBy(() -> design.get(1, TimeUnit.SECONDS)).isInstanceOf(TimeoutException.class);
                db.update("DELETE FROM fitting_photos WHERE user_id = ?", leaving.id());
                db.update("DELETE FROM fitting_records WHERE user_id = ?", leaving.id());
                db.update("DELETE FROM users WHERE user_id = ?", leaving.id());
                return List.of(hall, design);
            });
            for (var pending : saves) {
                var response = pending.get(10, TimeUnit.SECONDS);
                assertThat(response.getStatus()).isEqualTo(401);
                assertThat(response.getContentAsString()).contains("AUTH4012");
            }
        } finally {
            executor.shutdownNow();
        }
        assertThat(rows(leaving)).containsOnly(0);
    }

    /** 탈퇴가 먼저 끝난 회원의 취향 평가도 FK 위반 500이 아니라 401 AUTH4012다. */
    @Test
    void tasteFeedbackSaveAfterWithdrawalIsUnauthorized() {
        long gone = db.queryForObject("SELECT COALESCE(MAX(user_id), 0) + 1000 FROM users", Long.class);
        long curated = db.queryForObject("SELECT MAX(design_id) FROM dress_designs WHERE kind = 'CURATED'", Long.class);

        assertThatThrownBy(() -> feedbacks.save(gone, curated, Preference.LIKE))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.status().value()).isEqualTo(401);
                    assertThat(e.code()).isEqualTo("AUTH4012");
                });
        assertThat(db.queryForObject("SELECT COUNT(*) FROM taste_feedback WHERE user_id = ?", Integer.class, gone)).isZero();
    }

    /** 탈퇴가 회원 행을 잠근 동안 들어온 취향 평가는 새로 저장하든 덮어쓰든 기다렸다가 401을 받는다. */
    @Test
    void tasteFeedbackSaveWaitsForWithdrawal() throws Exception {
        var leaving = member();
        // member()는 첫 번째 기본 이미지에만 평가를 남긴다.
        long rated = db.queryForObject("SELECT MIN(design_id) FROM dress_designs WHERE kind = 'CURATED'", Long.class);
        long unrated = db.queryForObject("SELECT MAX(design_id) FROM dress_designs WHERE kind = 'CURATED'", Long.class);
        assertThat(unrated).isNotEqualTo(rated);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var saves = transaction.execute(status -> {
                db.queryForList("SELECT user_id FROM users WHERE user_id = ? FOR UPDATE", leaving.id());
                var pending = List.of(unrated, rated).stream().map(design -> executor.submit(() -> mvc.perform(
                        post("/feedbacks").header("Authorization", leaving.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"designId\":%d,\"preference\":\"DISLIKE\"}".formatted(design)))
                        .andReturn().getResponse())).toList();
                for (var save : pending) {
                    assertThatThrownBy(() -> save.get(1, TimeUnit.SECONDS)).isInstanceOf(TimeoutException.class);
                }
                db.update("DELETE FROM fitting_photos WHERE user_id = ?", leaving.id());
                db.update("DELETE FROM fitting_records WHERE user_id = ?", leaving.id());
                db.update("DELETE FROM users WHERE user_id = ?", leaving.id());
                return pending;
            });
            for (var save : saves) {
                var response = save.get(10, TimeUnit.SECONDS);
                assertThat(response.getStatus()).isEqualTo(401);
                assertThat(response.getContentAsString()).contains("AUTH4012");
            }
        } finally {
            executor.shutdownNow();
        }
        assertThat(rows(leaving)).containsOnly(0);
    }

    @Test
    void documentsWithdrawal() throws Exception {
        mvc.perform(get("/v3/api-docs").header("Authorization", member().token())).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/me'].delete.responses['200'].content").exists())
                .andExpect(jsonPath("$.paths['/me'].delete.responses['401']").exists());
    }
}
