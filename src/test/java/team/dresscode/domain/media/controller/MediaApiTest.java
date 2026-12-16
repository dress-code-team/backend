package team.dresscode.domain.media.controller;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import team.dresscode.domain.auth.service.AccessTokenService;
import team.dresscode.domain.media.PhotoFixtures;
import team.dresscode.domain.member.repository.UserRepository;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "springdoc.api-docs.enabled=true")
class MediaApiTest {
    private static final int LIMIT = 10 * 1024 * 1024;
    private static final byte[] JPEG = PhotoFixtures.JPEG;
    private static final byte[] PNG = PhotoFixtures.PNG;
    private static final byte[] WEBP = PhotoFixtures.WEBP;
    private static final Path STORAGE = temporaryDirectory();

    @Autowired AccessTokenService tokens;
    @Autowired UserRepository users;
    @Autowired JdbcTemplate db;
    @LocalServerPort int port;
    private final JsonMapper json = JsonMapper.builder().build();

    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry registry) {
        registry.add("storage.local.dir", STORAGE::toString);
    }

    private static Path temporaryDirectory() {
        try {
            return Files.createTempDirectory("media-test");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private long newUser() {
        return users.findOrCreate("media-" + UUID.randomUUID(), "다운").id();
    }

    private HttpResponse<String> send(String method, String path, String token, String contentType, byte[] body)
            throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofByteArray(body));
        if (contentType != null) {
            request.header("Content-Type", contentType);
        }
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    /** 파일 이름과 Content-Type은 내용과 다를 수 있으므로 일부러 고정한다. */
    private HttpResponse<String> upload(String token, String partName, byte[] content) throws Exception {
        var body = new ByteArrayOutputStream();
        body.write(("--edge\r\nContent-Disposition: form-data; name=\"" + partName + "\"; filename=\"a.jpg\"\r\n"
                + "Content-Type: image/jpeg\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(content);
        body.write("\r\n--edge--\r\n".getBytes(StandardCharsets.UTF_8));
        return send("POST", "/media", token, "multipart/form-data; boundary=edge", body.toByteArray());
    }

    private void assertError(HttpResponse<String> response, int status, String code) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        assertThat(response.body()).contains("\"success\":false", "\"code\":\"" + code + "\"");
    }

    private JsonNode uploaded(HttpResponse<String> response) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        assertThat(response.body()).contains("\"code\":\"COMMON201\"");
        return json.readTree(response.body()).get("data");
    }

    private int photos(long userId) {
        return db.queryForObject("SELECT COUNT(*) FROM fitting_photos WHERE user_id = ?", Integer.class, userId);
    }

    private static byte[] jpegOfSize(int size) {
        return Arrays.copyOf(JPEG, size);
    }

    @Test
    void storesEachAllowedTypeByContentAsAnUnattachedPhotoOfTheCaller() throws Exception {
        var userId = newUser();
        var token = tokens.issue(userId, 1L);
        var cases = new Object[][] {{JPEG, "image/jpeg", ".jpg"}, {PNG, "image/png", ".png"},
                {WEBP, "image/webp", ".webp"}};
        for (var item : cases) {
            var content = (byte[]) item[0];
            var data = uploaded(upload(token, "file", content));
            long mediaId = data.get("mediaId").asLong();
            assertThat(data.get("url").asString()).endsWith("/files/fittings/" + mediaId);

            var row = db.queryForMap("SELECT user_id, fitting_id, storage_key, mime_type, byte_size "
                    + "FROM fitting_photos WHERE media_id = ?", mediaId);
            assertThat(((Number) row.get("user_id")).longValue()).isEqualTo(userId);
            assertThat(row.get("fitting_id")).isNull();
            assertThat(row.get("mime_type")).isEqualTo(item[1]);
            assertThat(((Number) row.get("byte_size")).intValue()).isEqualTo(content.length);
            var key = (String) row.get("storage_key");
            assertThat(key).startsWith("fittings/").endsWith((String) item[2]);
            assertThat(Files.readAllBytes(STORAGE.resolve(key))).isEqualTo(content);
        }
    }

    @Test
    void acceptsExactlyTenMegabytesAndRejectsMore() throws Exception {
        var userId = newUser();
        var token = tokens.issue(userId, 1L);
        uploaded(upload(token, "file", jpegOfSize(LIMIT)));
        assertError(upload(token, "file", jpegOfSize(LIMIT + 1)), 400, "MEDIA4002");
        // 요청 전체 한도(11MB)를 넘어도 연결이 끊기지 않고 같은 응답을 받는다.
        assertError(upload(token, "file", jpegOfSize(15 * 1024 * 1024)), 400, "MEDIA4002");
        assertThat(photos(userId)).isEqualTo(1);
    }

    @Test
    void rejectsTruncatedPhotosOfEachTypeWithoutStoring() throws Exception {
        var userId = newUser();
        var token = tokens.issue(userId, 1L);
        long filesBefore = storedFiles();
        // 앞부분은 맞지만 중간에 끊긴 파일. 형식 오류와 같은 MEDIA4001이고 파일도 행도 남지 않는다.
        for (var full : new byte[][] {JPEG, PNG, WEBP}) {
            assertError(upload(token, "file", Arrays.copyOf(full, full.length / 2)), 400, "MEDIA4001");
            assertError(upload(token, "file", Arrays.copyOf(full, full.length - 1)), 400, "MEDIA4001");
        }
        assertThat(photos(userId)).isZero();
        assertThat(storedFiles()).isEqualTo(filesBefore);
        // 끝 표시 뒤에 덧붙은 바이트가 있는 정상 파일은 받는다.
        uploaded(upload(token, "file", Arrays.copyOf(JPEG, JPEG.length + 100)));
        assertThat(photos(userId)).isEqualTo(1);
    }

    private long storedFiles() throws IOException {
        try (var files = Files.walk(STORAGE)) {
            return files.filter(Files::isRegularFile).count();
        }
    }

    @Test
    void rejectsOtherContentAndMalformedRequestsWithoutStoring() throws Exception {
        var userId = newUser();
        var token = tokens.issue(userId, 1L);
        for (var content : new String[] {"GIF89a-not-allowed", "그냥 글", "RIFF\4\0\0\0WAVEfmt ", "RIFF", "<svg/>"}) {
            assertError(upload(token, "file", content.getBytes(StandardCharsets.UTF_8)), 400, "MEDIA4001");
        }
        assertError(upload(token, "file", new byte[0]), 400, "COMMON400");
        assertError(upload(token, "other", JPEG), 400, "COMMON400");
        assertError(send("POST", "/media", token, "multipart/form-data; boundary=edge",
                "broken".getBytes(StandardCharsets.UTF_8)), 400, "COMMON400");
        assertError(send("POST", "/media", token, "application/json", "{}".getBytes(StandardCharsets.UTF_8)),
                415, "COMMON415");
        assertError(upload(null, "file", JPEG), 401, "AUTH401");
        assertThat(photos(userId)).isZero();
    }

    @Test
    void uploadedPhotoCanBeAttachedOnlyByItsOwnerAndIsNotServedByFileName() throws Exception {
        var owner = newUser();
        var other = newUser();
        long mediaId = uploaded(upload(tokens.issue(owner, 1L), "file", PNG)).get("mediaId").asLong();
        var key = db.queryForObject("SELECT storage_key FROM fitting_photos WHERE media_id = ?", String.class, mediaId);
        for (var userId : new long[] {owner, other}) {
            var response = send("GET", "/files/" + key, tokens.issue(userId, 1L), null, null);
            assertThat(response.statusCode()).as(response.body()).isGreaterThanOrEqualTo(400).isLessThan(500);
        }

        var body = ("{\"shopName\":\"샵\",\"rating\":5,\"photoMediaIds\":[" + mediaId + "]}")
                .getBytes(StandardCharsets.UTF_8);
        var foreign = send("POST", "/me/fittings", tokens.issue(other, 1L), "application/json", body);
        assertThat(foreign.statusCode()).as(foreign.body()).isGreaterThanOrEqualTo(400).isLessThan(500);
        var mine = send("POST", "/me/fittings", tokens.issue(owner, 1L), "application/json", body);
        assertThat(mine.statusCode()).as(mine.body()).isEqualTo(201);
    }

    @Test
    void returnedUrlShowsTheOwnPhotoBeforeItIsAttached() throws Exception {
        var owner = newUser();
        var url = uploaded(upload(tokens.issue(owner, 1L), "file", PNG)).get("url").asString();
        var path = URI.create(url).getPath();

        var mine = send("GET", path, tokens.issue(owner, 1L), null, null);
        assertThat(mine.statusCode()).as(mine.body()).isEqualTo(200);
        assertThat(mine.headers().firstValue("Content-Type")).contains("image/png");
        assertThat(mine.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
        assertError(send("GET", path, tokens.issue(newUser(), 1L), null, null), 404, "TOUR404");
        assertError(send("GET", path, null, null, null), 401, "AUTH401");
    }

    @Test
    void apiDocsDescribeTheUpload() throws Exception {
        // 문서 경로는 local 프로필에서만 열려 있어 로그인한 상태로 읽는다.
        var docs = send("GET", "/v3/api-docs", tokens.issue(newUser(), 1L), null, null);
        var post = json.readTree(docs.body()).get("paths").get("/media").get("post");
        assertThat(post.get("requestBody").get("content").has("multipart/form-data")).isTrue();
        assertThat(post.get("responses").has("201")).isTrue();
        assertThat(post.get("responses").get("415").get("content").toString()).contains("ApiResponse");
        assertThat(post.get("responses").get("503").get("description").asString()).contains("MEDIA5031");
    }
}
