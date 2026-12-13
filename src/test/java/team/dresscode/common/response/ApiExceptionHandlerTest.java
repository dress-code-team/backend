package team.dresscode.common.response;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class ApiExceptionHandlerTest {
    @Autowired WebApplicationContext context;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    private static void expectError(ResultActions result, String code) throws Exception {
        result.andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.code").value(code))
            .andExpect(jsonPath("$.message").isNotEmpty())
            .andExpect(jsonPath("$.data").value((Object) null));
    }

    @Test
    void unknownPathReturnsCommon404() throws Exception {
        expectError(mvc.perform(get("/no-such-path")).andExpect(status().isNotFound()), "COMMON404");
    }

    @Test
    void unsupportedMethodReturnsCommon405() throws Exception {
        expectError(mvc.perform(delete("/test/errors/json-only")).andExpect(status().isMethodNotAllowed()), "COMMON405");
    }

    @Test
    void unsupportedContentTypeReturnsCommon415() throws Exception {
        expectError(mvc.perform(post("/test/errors/json-only").contentType(MediaType.TEXT_PLAIN).content("x"))
            .andExpect(status().isUnsupportedMediaType()), "COMMON415");
    }

    @Test
    void unreadableBodyReturnsCommon400() throws Exception {
        expectError(mvc.perform(post("/test/errors/json-only").contentType(MediaType.APPLICATION_JSON).content("not json"))
            .andExpect(status().isBadRequest()), "COMMON400");
    }

    @Test
    void unexpectedExceptionReturnsCommon500() throws Exception {
        expectError(mvc.perform(get("/test/errors/unexpected")).andExpect(status().isInternalServerError()), "COMMON500");
    }
}
