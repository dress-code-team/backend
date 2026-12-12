package team.dresscode.config;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import team.dresscode.common.ApiResponse;
import team.dresscode.common.ErrorCode;
import tools.jackson.databind.json.JsonMapper;

@Component
class SecurityErrorHandler implements AuthenticationEntryPoint, AccessDeniedHandler {
    private final JsonMapper json;

    SecurityErrorHandler(JsonMapper json) {
        this.json = json;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException e)
            throws IOException {
        var error = ErrorCode.AUTH401;
        if (e instanceof InvalidBearerTokenException) {
            var expired = e.getCause() instanceof JwtValidationException invalid && invalid.getErrors().stream()
                    .anyMatch(it -> it.getDescription().startsWith("Jwt expired"));
            error = expired ? ErrorCode.AUTH4011 : ErrorCode.AUTH4012;
        }
        write(response, error);
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException e)
            throws IOException {
        write(response, ErrorCode.COMMON403);
    }

    private void write(HttpServletResponse response, ErrorCode error) throws IOException {
        response.setStatus(error.status().value());
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(json.writeValueAsString(ApiResponse.fail(error)));
    }
}
