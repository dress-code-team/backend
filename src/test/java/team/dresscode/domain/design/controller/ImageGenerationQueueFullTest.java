package team.dresscode.domain.design.controller;

import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import team.dresscode.domain.auth.service.AccessTokenService;
import team.dresscode.domain.design.service.ImageGenerator;
import tools.jackson.databind.ObjectMapper;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 대기열이 가득 차 처리를 맡기지 못한 경우. */
@SpringBootTest
class ImageGenerationQueueFullTest {
    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired AccessTokenService accessTokens;
    @MockitoBean ImageGenerator generator;
    @MockitoBean(name = "imageGenerationExecutor") Executor executor;
    MockMvc mvc;
    long user;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        var subject = UUID.randomUUID().toString();
        db.update("INSERT INTO users (auth_subject, nickname) VALUES (?, '테스트')", subject);
        user = db.queryForObject("SELECT user_id FROM users WHERE auth_subject = ?", Long.class, subject);
        doThrow(new RejectedExecutionException("queue full")).when(executor).execute(any());
    }

    @AfterEach
    void clean() {
        db.update("DELETE FROM users WHERE user_id = ?", user);
    }

    @Test
    void reportsFailedInsteadOfPendingWhenQueueIsFull() throws Exception {
        var bearer = "Bearer " + accessTokens.issue(user, null);
        var design = mvc.perform(post("/designs").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"usage\": \"BASE\", \"tagIds\": [11]}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long input = json.readTree(design).at("/data/designId").asLong();

        var accepted = mvc.perform(post("/image-generation-jobs").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"inputDesignId\": %d, \"requestKey\": \"k\"}".formatted(input)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.status").value("FAILED"))
                .andReturn().getResponse().getContentAsString();

        long jobId = json.readTree(accepted).at("/data/jobId").asLong();
        mvc.perform(get("/image-generation-jobs/" + jobId).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("FAILED"))
                .andExpect(jsonPath("$.data.errorCode").value("GENERATION_FAILED"));
        verify(generator, never()).generate(anyString());
    }
}
