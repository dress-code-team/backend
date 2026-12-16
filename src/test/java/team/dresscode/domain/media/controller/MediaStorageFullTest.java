package team.dresscode.domain.media.controller;

import java.io.IOException;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import team.dresscode.common.storage.ImageStorage;
import team.dresscode.common.storage.StorageFullException;
import team.dresscode.domain.auth.service.AccessTokenService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 여유 공간 확인을 통과한 뒤 쓰는 도중 공간이 차도 500이 아니라 같은 503 MEDIA5031이어야 한다. */
@SpringBootTest(properties = "storage.local.dir=build/test-storage-media-full")
class MediaStorageFullTest {
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 1, 2, 3};

    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate db;
    @Autowired AccessTokenService accessTokens;
    @MockitoSpyBean ImageStorage storage;
    MockMvc mvc;
    long user;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        var subject = UUID.randomUUID().toString();
        db.update("INSERT INTO users (auth_subject, nickname) VALUES (?, '테스트')", subject);
        user = db.queryForObject("SELECT user_id FROM users WHERE auth_subject = ?", Long.class, subject);
    }

    @AfterEach
    void clean() {
        db.update("DELETE FROM users WHERE user_id = ?", user);
    }

    @Test
    void aDiskThatFillsDuringTheWriteGives503WithoutARow() throws Exception {
        doThrow(new StorageFullException(new IOException("No space left on device")))
                .when(storage).save(anyString(), anyString(), any());

        mvc.perform(multipart("/media").file(new MockMultipartFile("file", "a.png", "image/png", PNG))
                        .header("Authorization", "Bearer " + accessTokens.issue(user, null)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("MEDIA5031"));

        assertThat(db.queryForObject("SELECT COUNT(*) FROM fitting_photos WHERE user_id = ?", Integer.class, user))
                .isZero();
    }
}
