package team.dresscode.domain.member.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import team.dresscode.common.response.ApiResponse;
import team.dresscode.domain.member.controller.dto.MeResponse;
import team.dresscode.domain.member.controller.dto.UpdateMeRequest;
import team.dresscode.domain.member.controller.dto.UpdateMeResponse;
import team.dresscode.domain.member.service.MemberService;
import team.dresscode.domain.member.service.WithdrawalService;

@RestController
@RequestMapping("/me")
@SecurityRequirement(name = "bearer")
class MemberController {
    private final MemberService members;
    private final WithdrawalService withdrawals;

    MemberController(MemberService members, WithdrawalService withdrawals) {
        this.members = members;
        this.withdrawals = withdrawals;
    }

    @GetMapping
    @Operation(summary = "내 정보 조회")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "COMMON200",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
            description = "AUTH401, AUTH4011, AUTH4012",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    ApiResponse<MeResponse> find(@AuthenticationPrincipal Jwt jwt) {
        long userId = Long.parseLong(jwt.getSubject());
        var me = members.me(userId);
        return ApiResponse.ok("요청에 성공했습니다.", new MeResponse(userId, me.nickname(), me.terminologyEnabled(),
                me.hasBaseDesign(), me.hasHall()));
    }

    @PatchMapping
    @Operation(summary = "내 정보 수정", description = "보낸 값만 바뀐다.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "COMMON200",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
            description = "COMMON400: 닉네임이 비었거나 20자 초과, 줄바꿈·제어 문자 포함, 값의 형식이 다름",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
            description = "AUTH401, AUTH4011, AUTH4012",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    ApiResponse<UpdateMeResponse> update(@AuthenticationPrincipal Jwt jwt, @RequestBody UpdateMeRequest request) {
        long userId = Long.parseLong(jwt.getSubject());
        var profile = members.update(userId, request.nickname(), request.terminologyEnabled());
        return ApiResponse.ok("내 정보를 수정했습니다.",
                new UpdateMeResponse(userId, profile.nickname(), profile.terminologyEnabled()));
    }

    @DeleteMapping
    @Operation(summary = "회원 탈퇴", description = "계정과 기록, 이미지, 사진을 바로 삭제한다. 되돌릴 수 없다.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "COMMON200",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
            description = "AUTH401, AUTH4011, AUTH4012",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    ApiResponse<Void> withdraw(@AuthenticationPrincipal Jwt jwt) {
        withdrawals.withdraw(Long.parseLong(jwt.getSubject()));
        return ApiResponse.ok("탈퇴했습니다.", null);
    }
}
