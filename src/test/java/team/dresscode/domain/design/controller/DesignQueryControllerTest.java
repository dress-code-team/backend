package team.dresscode.domain.design.controller;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import team.dresscode.domain.auth.service.AccessTokenService;
import team.dresscode.domain.design.service.LatestBaseDesign;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "storage.public-base-url=http://test.local")
@Transactional
class DesignQueryControllerTest {
    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate db;
    @Autowired AccessTokenService accessTokens;
    @Autowired LatestBaseDesign latestBase;
    MockMvc mvc;
    long user;
    long otherUser;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        user = createUser();
        otherUser = createUser();
    }

    private long createUser() {
        var subject = UUID.randomUUID().toString();
        db.update("INSERT INTO users (auth_subject, nickname) VALUES (?, '테스트')", subject);
        return db.queryForObject("SELECT user_id FROM users WHERE auth_subject = ?", Long.class, subject);
    }

    private ResultActions getAs(long userId, String path) throws Exception {
        return mvc.perform(get(path).header("Authorization", "Bearer " + accessTokens.issue(userId, null)));
    }

    /** createdAt은 한국 시각 2026-12-10의 "시:분"이다. */
    private long design(Long owner, String kind, String usage, String imageKey, String freeText, String createdAt) {
        db.update("""
                INSERT INTO dress_designs (user_id, kind, usage_type, image_key, free_text, created_at)
                VALUES (?, ?, ?, ?, ?, CONVERT_TZ(?, '+09:00', @@session.time_zone))
                """, owner, kind, usage, imageKey, freeText, "2026-12-10 " + createdAt + ":00");
        return db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private void tag(long designId, String categoryCode, long tagId) {
        db.update("INSERT INTO design_tags (design_id, category_code, tag_id) VALUES (?, ?, ?)",
                designId, categoryCode, tagId);
    }

    /** 빌더 입력(A라인, 레이스, 기타 글)으로 만든 이미지 한 장. 결과 디자인 ID를 돌려준다. */
    private long generated(long owner, String usage, String createdAt) {
        return generated(owner, usage, createdAt, createdAt);
    }

    /** 이미지가 만들어진 시각(createdAt)과 작업이 끝난 시각(finishedAt)을 따로 정한다. */
    private long generated(long owner, String usage, String createdAt, String finishedAt) {
        long input = design(owner, "BUILDER_INPUT", usage, null, "진주 단추", createdAt);
        tag(input, "MATERIAL", 23);
        tag(input, "SILHOUETTE", 11);
        long result = design(owner, "GENERATED", usage, "designs/" + UUID.randomUUID() + ".webp", null, createdAt);
        db.update("""
                INSERT INTO image_generation_jobs
                    (user_id, input_design_id, result_design_id, request_key, status, finished_at)
                VALUES (?, ?, ?, ?, 'SUCCEEDED', CONVERT_TZ(?, '+09:00', @@session.time_zone))
                """, owner, input, result, UUID.randomUUID().toString(), "2026-12-10 " + finishedAt + ":00");
        return result;
    }

    private long inputOf(long generatedId) {
        return db.queryForObject("SELECT input_design_id FROM image_generation_jobs WHERE result_design_id = ?",
                Long.class, generatedId);
    }

    @Test
    void showsBuilderInputToOwner() throws Exception {
        long input = design(user, "BUILDER_INPUT", "FITTING", null, "진주 단추", "17:40");
        tag(input, "SHOULDER", 41);
        tag(input, "SILHOUETTE", 11);

        getAs(user, "/designs/" + input)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("COMMON200"))
                .andExpect(jsonPath("$.data.designId").value(input))
                .andExpect(jsonPath("$.data.kind").value("BUILDER_INPUT"))
                .andExpect(jsonPath("$.data.usage").value("FITTING"))
                .andExpect(jsonPath("$.data.imageUrl").value(nullValue()))
                .andExpect(jsonPath("$.data.inputDesignId").value(nullValue()))
                .andExpect(jsonPath("$.data.tags[*].tagId").value(contains(11, 41)))
                .andExpect(jsonPath("$.data.tags[0].categoryCode").value("SILHOUETTE"))
                .andExpect(jsonPath("$.data.tags[0].label").value("A라인"))
                .andExpect(jsonPath("$.data.freeText").value("진주 단추"))
                .andExpect(jsonPath("$.data.createdAt").value("2026-12-10T17:40:00+09:00"));
    }

    @Test
    void showsGeneratedImageWithTagsOfItsBuilderInput() throws Exception {
        long result = generated(user, "BASE", "17:40");
        String imageKey = db.queryForObject("SELECT image_key FROM dress_designs WHERE design_id = ?",
                String.class, result);

        getAs(user, "/designs/" + result)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.kind").value("GENERATED"))
                .andExpect(jsonPath("$.data.usage").value("BASE"))
                .andExpect(jsonPath("$.data.imageUrl").value("http://test.local/files/" + imageKey))
                .andExpect(jsonPath("$.data.inputDesignId").value(inputOf(result)))
                .andExpect(jsonPath("$.data.tags[*].label").value(contains("A라인", "레이스")))
                .andExpect(jsonPath("$.data.freeText").value("진주 단추"));
    }

    @Test
    void hidesDesignsOfOtherUsers() throws Exception {
        long result = generated(otherUser, "BASE", "17:40");

        for (long designId : new long[] {result, inputOf(result), 999_999_999L}) {
            getAs(user, "/designs/" + designId)
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("DESIGN404"));
        }
    }

    @Test
    void showsCuratedImageToAnyone() throws Exception {
        long curated = design(null, "CURATED", null, "designs/curated-1.webp", null, "09:00");
        tag(curated, "SILHOUETTE", 13);

        getAs(user, "/designs/" + curated)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.kind").value("CURATED"))
                .andExpect(jsonPath("$.data.usage").value(nullValue()))
                .andExpect(jsonPath("$.data.imageUrl").value("http://test.local/files/designs/curated-1.webp"))
                .andExpect(jsonPath("$.data.inputDesignId").value(nullValue()))
                .andExpect(jsonPath("$.data.tags[*].label").value(contains("머메이드")));
    }

    @Test
    void rejectsDetailWithoutTokenOrWithInvalidId() throws Exception {
        mvc.perform(get("/designs/1")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH401"));
        getAs(user, "/designs/abc").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON400"));
    }

    @Test
    void listsMyGeneratedImagesNewestFirst() throws Exception {
        long oldest = generated(user, "BASE", "10:00");
        long fitting = generated(user, "FITTING", "11:00");
        long newest = generated(user, "BASE", "12:00");
        generated(otherUser, "BASE", "13:00");

        getAs(user, "/me/designs")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("COMMON200"))
                // 빌더 입력과 남의 이미지는 나오지 않는다.
                .andExpect(jsonPath("$.data.content[*].designId").value(contains(
                        (int) newest, (int) fitting, (int) oldest)))
                .andExpect(jsonPath("$.data.content[0].kind").value("GENERATED"))
                .andExpect(jsonPath("$.data.content[0].usage").value("BASE"))
                .andExpect(jsonPath("$.data.content[0].imageUrl").isNotEmpty())
                .andExpect(jsonPath("$.data.content[0].tags[*].label").value(contains("A라인", "레이스")))
                .andExpect(jsonPath("$.data.content[0].createdAt").value("2026-12-10T12:00:00+09:00"))
                .andExpect(jsonPath("$.data.page").value(0))
                .andExpect(jsonPath("$.data.size").value(20))
                .andExpect(jsonPath("$.data.totalElements").value(3))
                .andExpect(jsonPath("$.data.totalPages").value(1));
    }

    @Test
    void ordersImagesMadeAtTheSameTimeByNewestId() throws Exception {
        long first = generated(user, "BASE", "10:00");
        long second = generated(user, "BASE", "10:00");

        getAs(user, "/me/designs")
                .andExpect(jsonPath("$.data.content[*].designId").value(contains((int) second, (int) first)));
    }

    @Test
    void homeCardAndFittingMatchUseTheSameBaseDesign() throws Exception {
        // 먼저 만들어진 이미지의 작업이 더 늦게 끝난 경우. 기본 시안은 나중에 끝난 작업의 것이다.
        long finishedLater = generated(user, "BASE", "10:00", "10:05");
        long finishedEarlier = generated(user, "BASE", "10:01", "10:02");
        db.update("UPDATE design_tags SET tag_id = 13 WHERE design_id = ? AND category_code = 'SILHOUETTE'",
                inputOf(finishedLater));

        getAs(user, "/me/designs?usage=BASE&size=1")
                .andExpect(jsonPath("$.data.content[0].designId").value(finishedLater))
                .andExpect(jsonPath("$.data.content[0].tags[*].label").value(contains("머메이드", "레이스")));
        getAs(user, "/me/designs?usage=BASE")
                .andExpect(jsonPath("$.data.content[*].designId").value(contains(
                        (int) finishedLater, (int) finishedEarlier)));
        // 피팅 일치율이 쓰는 기본 시안 태그도 같은 이미지의 것이다.
        assertThat(latestBase.forUser(user)).containsEntry("SILHOUETTE", 13L);
    }

    @Test
    void leavesOutImagesWithoutSucceededJob() throws Exception {
        long linked = generated(user, "BASE", "10:00");
        // 작업과 연결이 끊긴 이미지와, 아직 끝나지 않은 작업.
        long orphan = design(user, "GENERATED", "BASE", "designs/orphan.webp", null, "11:00");
        long pendingInput = design(user, "BUILDER_INPUT", "BASE", null, null, "12:00");
        db.update("""
                INSERT INTO image_generation_jobs (user_id, input_design_id, request_key, status)
                VALUES (?, ?, 'pending', 'RUNNING')
                """, user, pendingInput);

        getAs(user, "/me/designs")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[*].designId").value(contains((int) linked)))
                .andExpect(jsonPath("$.data.totalElements").value(1));
        // 연결이 끊긴 이미지만 있어도 오류 없이 빈 목록이다.
        db.update("DELETE FROM dress_designs WHERE design_id = ?", linked);
        getAs(user, "/me/designs")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content", hasSize(0)));
        // 상세는 볼 수 있고 태그가 없다.
        getAs(user, "/designs/" + orphan)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.inputDesignId").value(nullValue()))
                .andExpect(jsonPath("$.data.tags", hasSize(0)));
    }

    @Test
    void filtersByUsageAndPages() throws Exception {
        long first = generated(user, "BASE", "10:00");
        generated(user, "FITTING", "11:00");
        long second = generated(user, "BASE", "12:00");
        long third = generated(user, "BASE", "13:00");

        // 홈의 기본 시안 카드: 가장 최근 기본 시안 한 장
        getAs(user, "/me/designs?usage=BASE&size=1")
                .andExpect(jsonPath("$.data.content[*].designId").value(contains((int) third)))
                .andExpect(jsonPath("$.data.totalElements").value(3))
                .andExpect(jsonPath("$.data.totalPages").value(3));
        getAs(user, "/me/designs?usage=BASE&page=1&size=2")
                .andExpect(jsonPath("$.data.content[*].designId").value(contains((int) first)))
                .andExpect(jsonPath("$.data.page").value(1))
                .andExpect(jsonPath("$.data.size").value(2))
                .andExpect(jsonPath("$.data.totalPages").value(2));
        getAs(user, "/me/designs?usage=BASE&size=2")
                .andExpect(jsonPath("$.data.content[*].designId").value(contains((int) third, (int) second)));
        getAs(user, "/me/designs?usage=FITTING")
                .andExpect(jsonPath("$.data.content", hasSize(1)));
        // 끝을 넘은 페이지는 빈 배열이다.
        getAs(user, "/me/designs?page=9")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content", hasSize(0)))
                .andExpect(jsonPath("$.data.totalElements").value(4));
    }

    @Test
    void returnsEmptyListWhenNothingGenerated() throws Exception {
        design(user, "BUILDER_INPUT", "BASE", null, "진주 단추", "10:00");

        getAs(user, "/me/designs")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content", hasSize(0)))
                .andExpect(jsonPath("$.data.totalElements").value(0))
                .andExpect(jsonPath("$.data.totalPages").value(0));
    }

    @Test
    void rejectsInvalidListParameters() throws Exception {
        getAs(user, "/me/designs?page=-1").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON400"))
                .andExpect(jsonPath("$.message").value("page는 0 이상이어야 합니다."));
        for (var size : new String[] {"0", "51"}) {
            getAs(user, "/me/designs?size=" + size).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("COMMON400"))
                    .andExpect(jsonPath("$.message").value("size는 1 이상 50 이하여야 합니다."));
        }
        getAs(user, "/me/designs?size=50").andExpect(status().isOk());
        // 건너뛸 개수가 int 범위 안이면 빈 목록, 넘으면 400이다.
        getAs(user, "/me/designs?page=42949672&size=50").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content", hasSize(0)));
        for (var query : new String[] {"page=42949673&size=50", "page=100000000&size=50", "page=2147483647&size=50",
                "page=2147483647&size=2"}) {
            getAs(user, "/me/designs?" + query).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("COMMON400"))
                    .andExpect(jsonPath("$.message").value("page가 너무 큽니다."));
        }
        for (var query : new String[] {"usage=WRONG", "page=abc", "size=abc"}) {
            getAs(user, "/me/designs?" + query).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("COMMON400"));
        }
        mvc.perform(get("/me/designs")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH401"));
    }
}
