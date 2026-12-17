package team.dresscode.domain.design.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import team.dresscode.common.auth.CurrentUserProvider;
import team.dresscode.common.response.ApiResponse;
import team.dresscode.domain.design.controller.dto.CreateDesignRequest;
import team.dresscode.domain.design.controller.dto.CuratedDesignsResponse;
import team.dresscode.domain.design.controller.dto.DesignDetailResponse;
import team.dresscode.domain.design.controller.dto.DesignResponse;
import team.dresscode.domain.design.service.DesignQueryService;
import team.dresscode.domain.design.service.DesignService;

@RestController
@RequestMapping("/designs")
@SecurityRequirement(name = "bearer")
public class DesignController {
    private final DesignService designService;
    private final DesignQueryService designQueryService;
    private final CurrentUserProvider currentUser;

    public DesignController(DesignService designService, DesignQueryService designQueryService,
            CurrentUserProvider currentUser) {
        this.designService = designService;
        this.designQueryService = designQueryService;
        this.currentUser = currentUser;
    }

    /** 빌더 입력 저장. 받은 designId를 이미지 생성 요청에 넘긴다. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "빌더 입력 저장")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "저장 성공 (COMMON201)")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "400",
            description = "COMMON400: 태그와 글이 모두 비었거나 글이 100자를 넘음, DESIGN4001: 없는 태그, DESIGN4002: 같은 분류에서 두 개 이상 선택",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    public ApiResponse<DesignResponse> create(@Valid @RequestBody CreateDesignRequest request) {
        var result = designService.saveBuilderInput(
                currentUser.currentUserId(), request.usage(), request.tagIds(), request.freeText());
        return ApiResponse.created(DesignResponse.from(result));
    }

    @GetMapping("/curated")
    @Operation(summary = "취향 탐색용 기본 이미지 조회",
            description = "준비해 둔 기본 이미지 중에서 선택지가 다양하게 섞이도록 골라 준다. 호출할 때마다 구성이 달라진다. "
                    + "준비된 이미지가 limit보다 적으면 있는 만큼만 돌려준다.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "COMMON200",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
            description = "COMMON400: limit이 숫자가 아니거나 1보다 작음",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "AUTH401, AUTH4011, AUTH4012",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    public ApiResponse<CuratedDesignsResponse> curated(
            @Parameter(description = "받을 이미지 수") @RequestParam(defaultValue = "5") int limit) {
        return ApiResponse.ok("요청에 성공했습니다.",
                CuratedDesignsResponse.from(designQueryService.pickCurated(limit)));
    }

    @GetMapping("/{designId}")
    @Operation(summary = "디자인 상세 조회",
            description = "기본 이미지(CURATED)는 누구나, 빌더 입력과 생성된 이미지는 만든 사람만 볼 수 있다.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "COMMON200",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "COMMON400: designId가 숫자가 아님",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "AUTH401, AUTH4011, AUTH4012",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "DESIGN404: 디자인이 없거나 다른 사람의 디자인",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    public ApiResponse<DesignDetailResponse> find(@PathVariable Long designId) {
        var userId = currentUser.currentUserId();
        var design = designQueryService.find(userId, designId);
        return ApiResponse.ok("요청에 성공했습니다.",
                DesignDetailResponse.from(design, designQueryService.remainingGenerations(userId, design)));
    }
}
