package team.dresscode.domain.design.controller;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 시드로 들어간 기본 이미지 24장을 대상으로 확인한다. */
@SpringBootTest(properties = {"storage.public-base-url=http://test.local", "springdoc.api-docs.enabled=true"})
@Transactional
class CuratedDesignControllerTest {
    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate db;
    @Autowired AccessTokenService accessTokens;
    MockMvc mvc;
    long user;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        var subject = UUID.randomUUID().toString();
        db.update("INSERT INTO users (auth_subject, nickname) VALUES (?, '테스트')", subject);
        user = db.queryForObject("SELECT user_id FROM users WHERE auth_subject = ?", Long.class, subject);
    }

    private ResultActions curated(String query) throws Exception {
        return mvc.perform(get("/designs/curated" + query)
                .header("Authorization", "Bearer " + accessTokens.issue(user, null)));
    }

    private List<Map<String, Object>> designs(String query) throws Exception {
        var body = curated(query).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.designs");
    }

    @Test
    void returnsFiveDesignsWithImageAndSixTagsByDefault() throws Exception {
        curated("")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.code").value("COMMON200"))
                .andExpect(jsonPath("$.data.designs", hasSize(5)))
                .andExpect(jsonPath("$.data.designs[0].designId").isNumber())
                .andExpect(jsonPath("$.data.designs[0].tags", hasSize(6)))
                .andExpect(jsonPath("$.data.designs[0].tags[0].categoryCode").value("SILHOUETTE"))
                .andExpect(jsonPath("$.data.designs[0].tags[0].label").isString())
                .andExpect(jsonPath("$.data.designs[0].kind").doesNotExist());

        for (var design : designs("")) {
            assertThat((String) design.get("imageUrl")).startsWith("http://test.local/files/designs/curated/");
            mvc.perform(get(((String) design.get("imageUrl")).substring("http://test.local".length())))
                    .andExpect(status().isOk());
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void mixesChoicesAndChangesBetweenCalls() throws Exception {
        var combinations = new HashSet<List<Object>>();
        for (int call = 0; call < 20; call++) {
            var designs = designs("");
            var designIds = designs.stream().map(design -> design.get("designId")).toList();
            assertThat(designIds).hasSize(5).doesNotHaveDuplicates();
            combinations.add(designIds.stream().sorted().toList());

            // 다섯 장에 전체 스타일이 네 가지 이상, 선택지가 20개 이상 나온다(전체 28개).
            var tagIds = designs.stream()
                    .flatMap(design -> ((List<Map<String, Object>>) design.get("tags")).stream())
                    .toList();
            assertThat(tagIds.stream().filter(tag -> tag.get("categoryCode").equals("SILHOUETTE"))
                    .map(tag -> tag.get("tagId")).distinct()).hasSizeGreaterThanOrEqualTo(4);
            assertThat(tagIds.stream().map(tag -> tag.get("tagId")).distinct().count()).isGreaterThanOrEqualTo(20);
        }
        assertThat(combinations).hasSizeGreaterThan(1);
    }

    @Test
    void returnsWhatExistsWhenLimitIsLargerThanPrepared() throws Exception {
        assertThat(designs("?limit=1")).hasSize(1);
        assertThat(designs("?limit=24")).hasSize(24);
        var all = designs("?limit=100");
        assertThat(all).hasSize(24);
        assertThat(all.stream().map(design -> design.get("designId"))).doesNotHaveDuplicates();
    }

    @Test
    void leavesOutOtherKindsAndCuratedDesignsWithoutImage() throws Exception {
        db.update("INSERT INTO dress_designs (kind) VALUES ('CURATED')");
        db.update("INSERT INTO dress_designs (user_id, kind, usage_type, image_key) VALUES (?, 'GENERATED', 'BASE', 'designs/mine.webp')",
                user);

        assertThat(designs("?limit=100")).hasSize(24);
    }

    @Test
    void rejectsInvalidLimit() throws Exception {
        for (var limit : new String[] {"0", "-1", "abc", "1.5"}) {
            curated("?limit=" + limit)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("COMMON400"));
        }
    }

    @Test
    void requiresLogin() throws Exception {
        mvc.perform(get("/designs/curated"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH401"));
    }

    @Test
    void documentsTheEndpoint() throws Exception {
        MockMvcBuilders.webAppContextSetup(context).build().perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/designs/curated'].get.parameters[0].name").value("limit"))
                .andExpect(jsonPath("$.paths['/designs/curated'].get.parameters[0].required").value(false))
                .andExpect(jsonPath("$.paths['/designs/curated'].get.responses['200']").exists())
                .andExpect(jsonPath("$.paths['/designs/curated'].get.responses['400']").exists())
                .andExpect(jsonPath("$.paths['/designs/curated'].get.responses['401']").exists())
                .andExpect(jsonPath("$.components.schemas.CuratedDesign.properties.imageUrl").exists())
                .andExpect(jsonPath("$.components.schemas.CuratedDesign.properties.kind").doesNotExist());
    }
}
