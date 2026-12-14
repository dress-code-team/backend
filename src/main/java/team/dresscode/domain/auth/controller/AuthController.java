package team.dresscode.domain.auth.controller;

import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import team.dresscode.common.response.ApiException;
import team.dresscode.common.response.ApiResponse;
import team.dresscode.common.response.ErrorCode;
import team.dresscode.domain.auth.controller.dto.GoogleLoginRequest;
import team.dresscode.domain.auth.controller.dto.LoginResponse;
import team.dresscode.domain.auth.controller.dto.RefreshRequest;
import team.dresscode.domain.auth.controller.dto.TokenResponse;
import team.dresscode.domain.auth.service.AuthService;
import team.dresscode.domain.auth.service.InvalidTokenException;
import team.dresscode.domain.design.service.LatestBaseDesign;

@RestController
@RequestMapping("/auth")
class AuthController {
    private final AuthService auth;
    private final LatestBaseDesign baseDesign;

    AuthController(AuthService auth, LatestBaseDesign baseDesign) {
        this.auth = auth;
        this.baseDesign = baseDesign;
    }

    @PostMapping("/google")
    ApiResponse<LoginResponse> google(@Valid @RequestBody GoogleLoginRequest request) {
        try {
            var login = auth.loginWithGoogle(request.code(), request.redirectUri());
            var user = login.user();
            return ApiResponse.ok("로그인에 성공했습니다.", new LoginResponse(
                    login.tokens().accessToken(), login.tokens().refreshToken(), user.isNew(),
                    new LoginResponse.User(user.id(), user.nickname()), baseDesign.existsForUser(user.id())));
        } catch (InvalidTokenException e) {
            throw new ApiException(ErrorCode.AUTH4001);
        }
    }

    @PostMapping("/refresh")
    ApiResponse<TokenResponse> refresh(@Valid @RequestBody RefreshRequest request) {
        try {
            var tokens = auth.refresh(request.refreshToken());
            return ApiResponse.ok("토큰을 갱신했습니다.",
                    new TokenResponse(tokens.accessToken(), tokens.refreshToken()));
        } catch (InvalidTokenException e) {
            throw new ApiException(ErrorCode.AUTH4012);
        }
    }

    @PostMapping("/logout")
    @SecurityRequirement(name = "bearer")
    ApiResponse<Void> logout(@AuthenticationPrincipal Jwt jwt) {
        auth.logout(Long.parseLong(jwt.getSubject()), jwt.getClaim("sid"));
        return ApiResponse.ok("로그아웃했습니다.", null);
    }
}
