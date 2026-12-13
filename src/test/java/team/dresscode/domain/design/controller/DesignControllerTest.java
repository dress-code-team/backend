package team.dresscode.domain.design.controller;

import jakarta.persistence.EntityManager;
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

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Transactional
class DesignControllerTest {
    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate db;
    @Autowired EntityManager entityManager;
    @Autowired AccessTokenService accessTokens;
    MockMvc mvc;
    long userId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        userId = createUser();
    }

    private long createUser() {
        var subject = UUID.randomUUID().toString();
        db.update("INSERT INTO users (auth_subject, nickname) VALUES (?, '테스트')", subject);
        return db.queryForObject("SELECT user_id FROM users WHERE auth_subject = ?", Long.class, subject);
    }

    private ResultActions create(String body) throws Exception {
        return create(userId, body);
    }

    private ResultActions create(long user, String body) throws Exception {
        return mvc.perform(post("/designs").header("Authorization", "Bearer " + accessTokens.issue(user, null))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private int designCount() {
        return db.queryForObject("SELECT COUNT(*) FROM dress_designs", Integer.class);
    }

    @Test
    void savesBuilderInputWithTagsAndFreeText() throws Exception {
        create("""
                {"usage": "BASE", "tagIds": [11, 23], "freeText": " 소매 끝에 작은 진주 단추 "}
                """)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.code").value("COMMON201"))
            .andExpect(jsonPath("$.data.designId").isNumber())
            .andExpect(jsonPath("$.data.kind").value("BUILDER_INPUT"))
            .andExpect(jsonPath("$.data.usage").value("BASE"))
            .andExpect(jsonPath("$.data.tags.length()").value(2))
            .andExpect(jsonPath("$.data.tags[0].tagId").value(11))
            .andExpect(jsonPath("$.data.tags[0].categoryCode").value("SILHOUETTE"))
            .andExpect(jsonPath("$.data.tags[0].label").value("A라인"))
            .andExpect(jsonPath("$.data.tags[1].categoryCode").value("MATERIAL"))
            .andExpect(jsonPath("$.data.freeText").value("소매 끝에 작은 진주 단추"));

        // 테스트 트랜잭션은 커밋되지 않으므로 SQL로 확인하기 전에 변경 내용을 DB로 보낸다.
        entityManager.flush();
        var saved = db.queryForMap(
                "SELECT user_id, kind, usage_type, free_text FROM dress_designs ORDER BY design_id DESC LIMIT 1");
        assertThat(saved.get("user_id")).isEqualTo(userId);
        assertThat(saved.get("kind")).isEqualTo("BUILDER_INPUT");
        assertThat(saved.get("usage_type")).isEqualTo("BASE");
        assertThat(db.queryForList("""
                SELECT CONCAT(category_code, ':', tag_id) FROM design_tags
                WHERE design_id = (SELECT MAX(design_id) FROM dress_designs) ORDER BY tag_id
                """, String.class)).containsExactly("SILHOUETTE:11", "MATERIAL:23");
    }

    @Test
    void savesEachDesignUnderTheTokenUser() throws Exception {
        long other = createUser();
        for (long user : new long[] {userId, other}) {
            create(user, """
                    {"usage": "BASE", "freeText": "회원 %d"}
                    """.formatted(user)).andExpect(status().isCreated());
        }
        entityManager.flush();
        for (long user : new long[] {userId, other}) {
            assertThat(db.queryForList("SELECT free_text FROM dress_designs WHERE user_id = ?", String.class, user))
                    .containsExactly("회원 " + user);
        }
    }

    @Test
    void rejectsRequestWithoutToken() throws Exception {
        mvc.perform(post("/designs").contentType(MediaType.APPLICATION_JSON)
                .content("{\"usage\": \"BASE\", \"freeText\": \"진주\"}"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("AUTH401"));
    }

    @Test
    void savesFreeTextOnlyForFitting() throws Exception {
        create("""
                {"usage": "FITTING", "freeText": "등이 깊게 파인 디자인"}
                """)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.usage").value("FITTING"))
            .andExpect(jsonPath("$.data.tags.length()").value(0))
            .andExpect(jsonPath("$.data.freeText").value("등이 깊게 파인 디자인"));
    }

    @Test
    void rejectsUnknownTag() throws Exception {
        var before = designCount();
        create("""
                {"usage": "BASE", "tagIds": [11, 9999]}
                """)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.code").value("DESIGN4001"))
            .andExpect(jsonPath("$.data").doesNotExist());
        assertThat(designCount()).isEqualTo(before);
    }

    @Test
    void rejectsTwoTagsInSameCategory() throws Exception {
        create("""
                {"usage": "BASE", "tagIds": [11, 13]}
                """)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("DESIGN4002"));
    }

    @Test
    void rejectsEmptyTagsAndBlankFreeText() throws Exception {
        create("""
                {"usage": "BASE", "tagIds": [], "freeText": "   "}
                """)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("COMMON400"));
    }

    @Test
    void rejectsFreeTextLongerThan100Characters() throws Exception {
        create("""
                {"usage": "BASE", "tagIds": [11], "freeText": "%s"}
                """.formatted("가".repeat(101)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("COMMON400"));
    }

    @Test
    void countsEmojiAsOneCharacter() throws Exception {
        create("""
                {"usage": "BASE", "freeText": "%s"}
                """.formatted("😀".repeat(100)))
            .andExpect(status().isCreated());
        create("""
                {"usage": "BASE", "freeText": "%s"}
                """.formatted("😀".repeat(101)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("COMMON400"));
    }

    @Test
    void rejectsMissingOrInvalidUsage() throws Exception {
        create("""
                {"tagIds": [11]}
                """)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("COMMON400"));
        create("""
                {"usage": "UNKNOWN", "tagIds": [11]}
                """)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("COMMON400"));
    }

    @Test
    void rejectsValuesOfWrongJsonType() throws Exception {
        var bodies = new String[] {
            "{\"usage\": 0, \"tagIds\": [11]}",
            "{\"usage\": \"BASE\", \"tagIds\": [11.9]}",
            "{\"usage\": \"BASE\", \"tagIds\": [\"11\"]}",
            "{\"usage\": \"BASE\", \"freeText\": 123}",
            "{\"usage\": \"BASE\", \"freeText\": true}"
        };
        long before = designCount();
        for (var body : bodies) {
            create(body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON400"));
        }
        assertThat(designCount()).isEqualTo(before);
    }
}
