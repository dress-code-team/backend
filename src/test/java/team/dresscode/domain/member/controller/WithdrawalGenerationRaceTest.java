package team.dresscode.domain.member.controller;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import team.dresscode.common.response.ApiException;
import team.dresscode.domain.auth.service.AccessTokenService;
import team.dresscode.domain.design.service.ImageGenerationService;
import team.dresscode.domain.design.service.ImageGenerator;
import team.dresscode.domain.design.service.ImageGenerator.GeneratedImage;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * 생성 작업 접수와 탈퇴가 겹쳐도 교착 없이 끝나는지 본다.
 * 접수가 디자인 행을 먼저 잠그면 작업 insert의 외래 키 검사가 users 행을 기다려 탈퇴와 서로 기다리게 된다(#65).
 * 외래 키 검사가 부모 행 잠금을 기다리는 MySQL 8.0·9.x에서만 드러난다. 로컬 MySQL 26.10에서는 고치기 전에도 통과한다.
 */
@SpringBootTest(properties = "storage.local.dir=build/test-storage-withdrawal-race")
class WithdrawalGenerationRaceTest {
    private static final int ROUNDS = 40;

    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired AccessTokenService accessTokens;
    @Autowired ImageGenerationService generation;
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
        members.forEach(id -> db.update("DELETE FROM users WHERE user_id = ?", id));
    }

    private record Member(long id, String token, long input) {}

    private Member member() throws Exception {
        var subject = UUID.randomUUID().toString();
        db.update("INSERT INTO users (auth_subject, nickname) VALUES (?, '경합')", subject);
        long id = db.queryForObject("SELECT user_id FROM users WHERE auth_subject = ?", Long.class, subject);
        members.add(id);
        var token = "Bearer " + accessTokens.issue(id, null);
        var response = mvc.perform(post("/designs").header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                .content("{\"usage\":\"FITTING\",\"tagIds\":[11]}")).andReturn().getResponse();
        return new Member(id, token, json.readTree(response.getContentAsString()).at("/data/designId").asLong());
    }

    /** 권한이 없거나 지표가 꺼져 있으면 -1이다. 교착 횟수는 보조 확인이고, 판단은 응답 코드로 한다. */
    private long deadlocks() {
        try {
            return db.queryForObject(
                    "SELECT COALESCE(SUM(count), 0) FROM information_schema.innodb_metrics WHERE name = 'lock_deadlocks'",
                    Long.class);
        } catch (DataAccessException e) {
            return -1;
        }
    }

    @Test
    void acceptAfterWithdrawalIsUnauthorized() throws Exception {
        var gone = member();
        db.update("DELETE FROM users WHERE user_id = ?", gone.id());

        assertThatThrownBy(() -> generation.request(gone.id(), gone.input(), UUID.randomUUID().toString()))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.status().value()).isEqualTo(401);
                    assertThat(e.code()).isEqualTo("AUTH4012");
                });
        assertThat(db.queryForObject("SELECT COUNT(*) FROM image_generation_jobs WHERE user_id = ?", Integer.class,
                gone.id())).isZero();
    }

    /** 접수와 탈퇴를 동시에 보내 반복해도 접수는 202 또는 401이고 탈퇴는 항상 200이다. */
    @Test
    void acceptAndWithdrawalRaceNeverFails() throws Exception {
        long before = deadlocks();
        var accepted = 0;
        var rejected = 0;
        var executor = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < ROUNDS; round++) {
                var m = member();
                var barrier = new CyclicBarrier(2);
                long delayMillis = round % 4;
                var accept = executor.submit(() -> {
                    barrier.await();
                    return mvc.perform(post("/image-generation-jobs").header("Authorization", m.token())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"inputDesignId\":%d,\"requestKey\":\"%s\"}".formatted(m.input(), UUID.randomUUID())))
                            .andReturn().getResponse().getStatus();
                });
                var withdraw = executor.submit(() -> {
                    barrier.await();
                    Thread.sleep(delayMillis);
                    return mvc.perform(delete("/me").header("Authorization", m.token())).andReturn().getResponse().getStatus();
                });
                int acceptStatus = accept.get(30, TimeUnit.SECONDS);
                assertThat(withdraw.get(30, TimeUnit.SECONDS)).as("탈퇴 round=%d", round).isEqualTo(200);
                assertThat(acceptStatus).as("접수 round=%d", round).isIn(202, 401);
                if (acceptStatus == 202) {
                    accepted++;
                } else {
                    rejected++;
                }
            }
        } finally {
            executor.shutdownNow();
        }
        assertThat(accepted + rejected).isEqualTo(ROUNDS);
        long after = deadlocks();
        if (before >= 0 && after >= 0) {
            assertThat(after - before).as("InnoDB 교착 횟수").isZero();
        }
    }
}
