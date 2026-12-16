package team.dresscode.common.storage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import team.dresscode.domain.auth.service.AccessTokenService;
import team.dresscode.domain.design.service.ImageGenerator;
import team.dresscode.domain.media.PhotoFixtures;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 거절 기준을 실제 디스크로는 채울 수 없는 값(100TB)으로 둬서 설정이 끝까지 이어지는지 본다.
 * 사진 업로드는 503 MEDIA5031, 이미지 생성은 생성기를 부르지 않고 GENERATION_FAILED여야 하고 파일과 행은 남지 않는다.
 */
@SpringBootTest(properties = {"storage.min-free.photo=100TB", "storage.min-free.generation=100TB"})
class DiskGuardApiTest {
    private static final byte[] PNG = PhotoFixtures.PNG;
    private static final Path STORAGE = temporaryDirectory();

    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired AccessTokenService accessTokens;
    @MockitoBean ImageGenerator generator;
    MockMvc mvc;
    long user;

    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry registry) {
        registry.add("storage.local.dir", STORAGE::toString);
    }

    private static Path temporaryDirectory() {
        try {
            return Files.createTempDirectory("disk-guard-test");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        var subject = UUID.randomUUID().toString();
        db.update("INSERT INTO users (auth_subject, nickname) VALUES (?, '테스트')", subject);
        user = db.queryForObject("SELECT user_id FROM users WHERE auth_subject = ?", Long.class, subject);
    }

    @AfterEach
    void clean() {
        // 작업과 디자인, 사진 행은 회원을 지울 때 함께 지워진다.
        db.update("DELETE FROM dress_designs WHERE user_id = ?", user);
        db.update("DELETE FROM users WHERE user_id = ?", user);
    }

    private String bearer() {
        return "Bearer " + accessTokens.issue(user, null);
    }

    private long storedFiles() throws IOException {
        try (Stream<Path> files = Files.walk(STORAGE)) {
            return files.filter(Files::isRegularFile).count();
        }
    }

    @Test
    void photoUploadIsRefusedWith503AndNothingIsStored() throws Exception {
        mvc.perform(multipart("/media").file(new MockMultipartFile("file", "a.png", "image/png", PNG))
                        .header("Authorization", bearer()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("MEDIA5031"));

        assertThat(db.queryForObject("SELECT COUNT(*) FROM fitting_photos WHERE user_id = ?", Integer.class, user))
                .isZero();
        assertThat(storedFiles()).isZero();
    }

    @Test
    void invalidUploadsStillGetTheirOwnErrorBeforeTheDiskIsChecked() throws Exception {
        mvc.perform(multipart("/media").file(new MockMultipartFile("file", "a.txt", "text/plain", "hello".getBytes()))
                        .header("Authorization", bearer()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MEDIA4001"));
    }

    @Test
    void imageGenerationIsRefusedBeforeCallingTheGeneratorAndLeavesNoFile() throws Exception {
        var design = mvc.perform(post("/designs").header("Authorization", bearer()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usage\": \"FITTING\", \"tagIds\": [11]}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long input = json.readTree(design).at("/data/designId").asLong();

        var accepted = mvc.perform(post("/image-generation-jobs").header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"inputDesignId\": %d, \"requestKey\": \"%s\"}".formatted(input, UUID.randomUUID())))
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        long jobId = json.readTree(accepted).at("/data/jobId").asLong();

        await().atMost(Duration.ofSeconds(10)).until(() -> db.queryForObject(
                "SELECT status IN ('SUCCEEDED', 'FAILED') FROM image_generation_jobs WHERE job_id = ?",
                Boolean.class, jobId));
        var job = db.queryForMap("SELECT * FROM image_generation_jobs WHERE job_id = ?", jobId);

        assertThat(job).containsEntry("status", "FAILED").containsEntry("error_code", "GENERATION_FAILED");
        verify(generator, never()).generate(anyString());
        assertThat(storedFiles()).isZero();
    }

    @Test
    void healthStaysUpSoDeploysAreNotBlockedWhileTheDiskIsTight() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }
}
