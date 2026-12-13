package team.dresscode.domain.hall.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import team.dresscode.common.response.ApiResponse;
import team.dresscode.domain.hall.controller.dto.HallRequest;
import team.dresscode.domain.hall.controller.dto.HallResponse;
import team.dresscode.domain.hall.repository.HallRepository;
import team.dresscode.domain.hall.service.HallService;

@RestController
@RequestMapping("/me/hall")
@SecurityRequirement(name = "bearer")
class HallController {
    private final HallService halls;

    HallController(HallService halls) {
        this.halls = halls;
    }

    @PutMapping
    @Operation(summary = "웨딩홀 등록, 수정", description = "보낸 값으로 전체를 덮어쓴다. 기존 이름을 유지하려면 name을 함께 보내야 한다.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "COMMON200",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
            description = "COMMON400: 분위기나 크기 값이 없거나 올바르지 않음, 이름이 100자 초과",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
            description = "AUTH401, AUTH4011, AUTH4012",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    ApiResponse<HallResponse> save(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody HallRequest request) {
        var hall = halls.save(Long.parseLong(jwt.getSubject()), request.mood(), request.size(), request.name());
        return ApiResponse.ok("웨딩홀을 저장했습니다.", response(hall));
    }

    @GetMapping
    @Operation(summary = "내 웨딩홀 조회", description = "등록 전이면 data가 null이다.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "COMMON200",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
            description = "AUTH401, AUTH4011, AUTH4012",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    ApiResponse<HallResponse> find(@AuthenticationPrincipal Jwt jwt) {
        var hall = halls.find(Long.parseLong(jwt.getSubject())).map(HallController::response).orElse(null);
        return ApiResponse.ok("요청에 성공했습니다.", hall);
    }

    private static HallResponse response(HallRepository.Hall hall) {
        return new HallResponse(hall.userId(), hall.mood(), hall.size(), hall.name());
    }
}
