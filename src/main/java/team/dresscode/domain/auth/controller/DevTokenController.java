package team.dresscode.domain.auth.controller;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import team.dresscode.common.response.ApiResponse;
import team.dresscode.domain.auth.controller.dto.DevTokenResponse;
import team.dresscode.domain.auth.service.DevTokenService;

@RestController
@Profile("local")
class DevTokenController {
    private final DevTokenService devTokens;

    DevTokenController(DevTokenService devTokens) {
        this.devTokens = devTokens;
    }

    @PostMapping("/dev/token")
    ApiResponse<DevTokenResponse> token() {
        var token = devTokens.issue();
        return ApiResponse.ok("테스트 토큰을 발급했습니다.",
                new DevTokenResponse(token.userId(), token.accessToken()));
    }
}
