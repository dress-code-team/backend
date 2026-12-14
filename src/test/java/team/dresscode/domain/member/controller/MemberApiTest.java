package team.dresscode.domain.member.controller;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import team.dresscode.domain.auth.service.AccessTokenService;
import team.dresscode.domain.design.repository.DesignUsage;
import team.dresscode.domain.design.repository.DressDesign;
import team.dresscode.domain.design.repository.DressDesignRepository;
import team.dresscode.domain.design.repository.ImageGenerationJob;
import team.dresscode.domain.design.repository.ImageGenerationJobRepository;
import team.dresscode.domain.hall.service.HallService;
import team.dresscode.domain.member.repository.UserRepository;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "springdoc.api-docs.enabled=true")
class MemberApiTest {
    @Autowired AccessTokenService tokens;
    @Autowired JwtEncoder encoder;
    @Autowired UserRepository users;
    @Autowired HallService halls;
    @Autowired DressDesignRepository designs;
    @Autowired ImageGenerationJobRepository jobs;
    @LocalServerPort int port;
    private final JsonMapper json = JsonMapper.builder().build();

    private long newUser() {
        return users.findOrCreate("me-" + UUID.randomUUID(), "다운").id();
    }

    private HttpResponse<String> send(String method, String path, String token, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode data(String method, long userId, String body) throws Exception {
        var response = send(method, "/me", tokens.issue(userId, 1L), body);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        assertThat(response.body()).contains("\"code\":\"COMMON200\"");
        return json.readTree(response.body()).get("data");
    }

    private void assertError(String method, String token, String body, int status, String code) throws Exception {
        var response = send(method, "/me", token, body);
        assertThat(response.statusCode()).as(body + " " + response.body()).isEqualTo(status);
        assertThat(response.body()).contains("\"success\":false", "\"code\":\"" + code + "\"");
    }

    private JsonNode expected(String value) {
        return json.readTree(value);
    }

    private void succeedBaseDesign(long userId) {
        var input = designs.save(DressDesign.builderInput(userId, DesignUsage.BASE, java.util.Map.of(), "레이스"));
        var job = jobs.save(new ImageGenerationJob(userId, input.getId(), UUID.randomUUID().toString()));
        job.succeed(designs.save(DressDesign.generated(userId, DesignUsage.BASE, UUID.randomUUID() + ".png")).getId());
        jobs.save(job);
    }

    @Test
    void newMemberSeesDefaultsAndFlagsFollowSavedData() throws Exception {
        var userId = newUser();
        assertThat(data("GET", userId, null)).isEqualTo(expected("""
                {"userId":%d,"nickname":"다운","terminologyEnabled":true,"hasBaseDesign":false,"hasHall":false}
                """.formatted(userId)));

        halls.save(userId, "BRIGHT", "SMALL", null);
        assertThat(data("GET", userId, null).get("hasHall").asBoolean()).isTrue();
        assertThat(data("GET", userId, null).get("hasBaseDesign").asBoolean()).isFalse();

        succeedBaseDesign(userId);
        assertThat(data("GET", userId, null).get("hasBaseDesign").asBoolean()).isTrue();
    }

    @Test
    void patchChangesOnlySentValuesOfTheCaller() throws Exception {
        var userId = newUser();
        var other = newUser();

        assertThat(data("PATCH", userId, "{\"terminologyEnabled\":false}")).isEqualTo(expected("""
                {"userId":%d,"nickname":"다운","terminologyEnabled":false}
                """.formatted(userId)));
        assertThat(data("PATCH", userId, "{\"nickname\":\"  새 이름  \"}")).isEqualTo(expected("""
                {"userId":%d,"nickname":"새 이름","terminologyEnabled":false}
                """.formatted(userId)));
        for (var unchanged : new String[] {"{}", "{\"nickname\":null,\"terminologyEnabled\":null}"}) {
            var after = data("PATCH", userId, unchanged);
            assertThat(after.get("nickname").asString()).isEqualTo("새 이름");
            assertThat(after.get("terminologyEnabled").asBoolean()).isFalse();
        }
        assertThat(data("GET", other, null).get("nickname").asString()).isEqualTo("다운");
        assertThat(data("GET", other, null).get("terminologyEnabled").asBoolean()).isTrue();
    }

    @Test
    void nicknameIsOneToTwentyCodePointsAfterStripping() throws Exception {
        var userId = newUser();
        for (var nickname : new String[] {"가", "가".repeat(20), "😀".repeat(20)}) {
            assertThat(data("PATCH", userId, "{\"nickname\":\" " + nickname + " \"}").get("nickname").asString())
                    .isEqualTo(nickname);
        }
        var token = tokens.issue(userId, 1L);
        for (var body : new String[] {"{\"nickname\":\"\"}", "{\"nickname\":\"   \"}",
                "{\"nickname\":\"" + "가".repeat(21) + "\"}", "{\"nickname\":\"" + "😀".repeat(21) + "\"}",
                "{\"nickname\":123}", "{\"terminologyEnabled\":\"true\"}", "{\"terminologyEnabled\":1}",
                "{\"nickname\":\"바뀌면 안 됨\",\"terminologyEnabled\":\"no\"}", "{"}) {
            assertError("PATCH", token, body, 400, "COMMON400");
        }
        assertThat(data("GET", userId, null).get("nickname").asString()).isEqualTo("😀".repeat(20));
    }

    @Test
    void nicknameTreatsNonBreakingSpacesAsSpaces() throws Exception {
        var userId = newUser();
        var token = tokens.issue(userId, 1L);
        for (var space : new String[] {"\\u00a0", "\\u2007", "\\u202f", "\\u00a0 \\u202f"}) {
            assertError("PATCH", token, "{\"nickname\":\"" + space + "\"}", 400, "COMMON400");
        }
        assertThat(data("GET", userId, null).get("nickname").asString()).isEqualTo("다운");

        // 앞뒤만 지우고 이름 안의 공백은 그대로 둔다.
        var saved = data("PATCH", userId, "{\"nickname\":\"\\u00a0새\\u00a0이름\\u202f\"}");
        assertThat(saved.get("nickname").asString()).isEqualTo("새" + Character.toString(0x00A0) + "이름");
    }

    @Test
    void nicknameNeedsSomethingVisibleAndNoLineBreaks() throws Exception {
        var userId = newUser();
        var token = tokens.issue(userId, 1L);
        for (var nickname : new String[] {"\\u200b", "\\u2060", "\\ufeff", "\\u200d", " \\u200b\\u00a0\\u2060 ",
                "가\n나", "가\r나", "가\t나", "가\\u2028나", "가\\u2029나", "가\\u0000나"}) {
            assertError("PATCH", token, "{\"nickname\":\"" + nickname.replace("\n", "\\n")
                    .replace("\r", "\\r").replace("\t", "\\t") + "\"}", 400, "COMMON400");
        }
        assertThat(data("GET", userId, null).get("nickname").asString()).isEqualTo("다운");

        var trimmed = data("PATCH", userId, "{\"nickname\":\"\\u200b\\n다운\\ufeff\\u2060\"}");
        assertThat(trimmed.get("nickname").asString()).isEqualTo("다운");

        // 조합 이모지를 잇는 U+200D는 서식 문자지만 지우지 않는다.
        var joiner = Character.toString(0x200D);
        var family = data("PATCH", userId, "{\"nickname\":\"👩\\u200d👩\\u200d👧\"}");
        assertThat(family.get("nickname").asString()).isEqualTo("👩" + joiner + "👩" + joiner + "👧");
    }

    @Test
    void rejectsMissingExpiredOrOrphanedTokens() throws Exception {
        for (var method : new String[] {"GET", "PATCH"}) {
            var body = method.equals("GET") ? null : "{}";
            assertError(method, null, body, 401, "AUTH401");
            var now = Instant.now();
            var expired = encoder.encode(JwtEncoderParameters.from(
                    JwsHeader.with(MacAlgorithm.HS256).build(),
                    JwtClaimsSet.builder().subject(Long.toString(newUser()))
                            .issuedAt(now.minusSeconds(120)).expiresAt(now.minusSeconds(60)).build())).getTokenValue();
            assertError(method, expired, body, 401, "AUTH4011");
            // 서명은 맞지만 회원이 없는 경우. 에러 코드는 보안 설정의 몫이라 거절되는지만 본다.
            assertThat(send(method, "/me", tokens.issue(Long.MAX_VALUE, 1L), body).statusCode()).isEqualTo(401);
        }
    }

    @Test
    void apiDocsDescribeBothOperations() throws Exception {
        // 문서 경로는 local 프로필에서만 열려 있어 로그인한 상태로 읽는다.
        var paths = json.readTree(send("GET", "/v3/api-docs", tokens.issue(newUser(), 1L), null).body()).get("paths").get("/me");
        assertThat(paths.has("get")).isTrue();
        assertThat(paths.has("patch")).isTrue();
    }
}
