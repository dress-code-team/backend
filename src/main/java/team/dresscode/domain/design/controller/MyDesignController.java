package team.dresscode.domain.design.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import team.dresscode.common.auth.CurrentUserProvider;
import team.dresscode.common.response.ApiResponse;
import team.dresscode.domain.design.controller.dto.DesignListResponse;
import team.dresscode.domain.design.repository.DesignUsage;
import team.dresscode.domain.design.service.DesignQueryService;

@RestController
@RequestMapping("/me/designs")
@SecurityRequirement(name = "bearer")
public class MyDesignController {
    private final DesignQueryService designQueryService;
    private final CurrentUserProvider currentUser;

    public MyDesignController(DesignQueryService designQueryService, CurrentUserProvider currentUser) {
        this.designQueryService = designQueryService;
        this.currentUser = currentUser;
    }

    /** 홈의 기본 시안 카드는 usage=BASE, size=1로 가장 최근 것을 읽는다. */
    @GetMapping
    @Operation(summary = "내 디자인 목록", description = "성공한 작업으로 만든 내 이미지를 최근에 끝난 것부터 조회한다. 없으면 content가 빈 배열이다.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "COMMON200",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
            description = "COMMON400: usage가 BASE, FITTING이 아님, page가 0 미만이거나 너무 큼, size가 1~50을 벗어남",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "AUTH401, AUTH4011, AUTH4012",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    public ApiResponse<DesignListResponse> list(
            @Parameter(description = "BASE(기본 시안) 또는 FITTING(입어본 드레스). 비우면 전체")
            @RequestParam(required = false) DesignUsage usage,
            @Parameter(description = "0부터 시작") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "1~50") @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok("요청에 성공했습니다.", DesignListResponse.from(
                designQueryService.findGenerated(currentUser.currentUserId(), usage, page, size)));
    }
}
