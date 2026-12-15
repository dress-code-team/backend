package team.dresscode.domain.catalog.controller;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import team.dresscode.domain.auth.service.AuthService;
import team.dresscode.domain.auth.service.GoogleCodeExchanger;
import team.dresscode.domain.auth.service.GoogleTokenVerifier;
import team.dresscode.domain.auth.service.GoogleUser;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "springdoc.api-docs.enabled=true")
class StyleTagApiTest {
    private static final long FIRST = 900_001;
    private static final long SECOND = 900_002;

    @MockitoBean GoogleTokenVerifier google;
    @MockitoBean GoogleCodeExchanger codes;
    @Autowired AuthService auth;
    @Autowired JdbcTemplate db;
    @Autowired JsonMapper json;
    @LocalServerPort int port;
    private String token;

    @BeforeEach
    void setUp() {
        when(codes.exchange("code", "uri")).thenReturn("id-token");
        when(google.verify("id-token")).thenReturn(new GoogleUser("tags-" + UUID.randomUUID(), "다운"));
        token = auth.loginWithGoogle("code", "uri").tokens().accessToken();
        // 초기 데이터와 겹치지 않는 ID로 순서와 null 설명을 확인할 태그를 넣는다.
        insert(SECOND, "TEST_B", "테스트 B", null);
        insert(FIRST, "TEST_A", "테스트 A", "설명");
    }

    @AfterEach
    void cleanUp() {
        db.update("DELETE FROM style_tags WHERE tag_id IN (?, ?)", FIRST, SECOND);
    }

    private void insert(long id, String code, String label, String help) {
        db.update("INSERT INTO style_tags (tag_id, category_code, code, label, help) VALUES (?, 'SILHOUETTE', ?, ?, ?)",
                id, code, label, help);
    }

    private HttpResponse<String> get(String path, String accessToken) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        if (accessToken != null) {
            request.header("Authorization", "Bearer " + accessToken);
        }
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode body(String path, String accessToken, int status) throws Exception {
        var response = get(path, accessToken);
        assertThat(response.statusCode()).isEqualTo(status);
        return json.readTree(response.body());
    }

    private JsonNode categories(String path) throws Exception {
        return body(path, token, 200).get("data").get("categories");
    }

    private static List<Long> ids(JsonNode tags) {
        return tags.valueStream().map(tag -> tag.get("tagId").asLong()).toList();
    }

    @Test
    void returnsSixCategoriesWithTagsInIdOrder() throws Exception {
        var categories = categories("/style-tags");
        assertThat(categories.size()).isEqualTo(6);
        assertThat(categories.get(0).get("categoryCode").asString()).isEqualTo("SILHOUETTE");
        assertThat(categories.get(0).get("label").asString()).isEqualTo("전체 스타일");
        assertThat(categories.get(5).get("categoryCode").asString()).isEqualTo("EMBELLISHMENT");
        var tags = categories.get(0).get("tags");
        var ids = ids(tags);
        assertThat(ids).isSorted().contains(FIRST, SECOND);
        var first = tags.get(ids.indexOf(FIRST));
        assertThat(first.get("code").asString()).isEqualTo("TEST_A");
        assertThat(first.get("label").asString()).isEqualTo("테스트 A");
        assertThat(first.get("description").asString()).isEqualTo("설명");
        assertThat(tags.get(ids.indexOf(SECOND)).get("description").isNull()).isTrue();
    }

    @Test
    void seededTagsAllHaveDescriptions() throws Exception {
        var categories = categories("/style-tags");
        var seeded = categories.valueStream().flatMap(category -> category.get("tags").valueStream())
                .filter(tag -> tag.get("tagId").asLong() < FIRST).toList();
        assertThat(seeded).hasSize(28)
                .allSatisfy(tag -> assertThat(tag.get("description").asString()).isNotBlank().hasSizeLessThanOrEqualTo(40));
        assertThat(seeded.get(0).get("description").asString()).isEqualTo("허리에서 아래로 자연스럽게 퍼져요");
    }

    @Test
    void filtersByCategory() throws Exception {
        var material = categories("/style-tags?categoryCode=MATERIAL");
        assertThat(material.size()).isEqualTo(1);
        assertThat(material.get(0).get("categoryCode").asString()).isEqualTo("MATERIAL");
        assertThat(ids(material.get(0).get("tags"))).contains(21L, 25L).doesNotContain(FIRST, SECOND);
        assertThat(categories("/style-tags?categoryCode=").size()).isEqualTo(6);
    }

    @Test
    void rejectsUnknownCategoryAndAnonymousRequest() throws Exception {
        assertThat(body("/style-tags?categoryCode=COLOR", token, 400).get("code").asString()).isEqualTo("COMMON400");
        assertThat(body("/style-tags", null, 401).get("code").asString()).isEqualTo("AUTH401");
    }

    @Test
    void codeIsUniqueWithinACategory() {
        assertThatThrownBy(() -> insert(900_003, "TEST_A", "다른 이름", null))
                .isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void apiDocsDescribeTheOperation() throws Exception {
        var responses = body("/v3/api-docs", token, 200).get("paths").get("/style-tags").get("get").get("responses");
        assertThat(responses.get("200").has("content")).isTrue();
        assertThat(responses.has("400")).isTrue();
        assertThat(responses.has("401")).isTrue();
    }

    @Test
    void apiDocsKeepStyleTagSchemasApartFromDesignTags() throws Exception {
        var schemas = body("/v3/api-docs", token, 200).get("components").get("schemas");
        assertThat(schemas.get("StyleTag").get("properties").propertyNames())
                .containsExactlyInAnyOrder("tagId", "code", "label", "description");
        assertThat(schemas.get("StyleTagCategory").get("properties").propertyNames())
                .containsExactlyInAnyOrder("categoryCode", "label", "description", "tags");
        assertThat(schemas.get("Tag").get("properties").propertyNames())
                .containsExactlyInAnyOrder("tagId", "categoryCode", "label");
    }
}
