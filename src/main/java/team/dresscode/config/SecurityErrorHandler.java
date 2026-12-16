package team.dresscode.config;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import team.dresscode.common.response.ApiResponse;
import team.dresscode.common.response.ErrorCode;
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
                    // 회원이 없는 토큰의 오류에는 설명이 없다.
                    .anyMatch(it -> it.getDescription() != null && it.getDescription().startsWith("Jwt expired"));
            error = expired ? ErrorCode.AUTH4011 : ErrorCode.AUTH4012;
        }
        write(response, error.status(), error.name(), error.message());
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException e)
            throws IOException {
        write(response, HttpStatus.FORBIDDEN, "COMMON403", "권한이 없습니다.");
    }

    private void write(HttpServletResponse response, HttpStatus status, String code, String message) throws IOException {
        response.setStatus(status.value());
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(json.writeValueAsString(ApiResponse.error(code, message)));
    }
}
