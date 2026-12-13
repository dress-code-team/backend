package team.dresscode.domain.design.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import team.dresscode.common.auth.CurrentUserProvider;
import team.dresscode.common.response.ApiResponse;
import team.dresscode.domain.design.controller.dto.CreateDesignRequest;
import team.dresscode.domain.design.controller.dto.DesignResponse;
import team.dresscode.domain.design.service.DesignService;

@RestController
@RequestMapping("/designs")
@SecurityRequirement(name = "bearer")
public class DesignController {
    private final DesignService designService;
    private final CurrentUserProvider currentUser;

    public DesignController(DesignService designService, CurrentUserProvider currentUser) {
        this.designService = designService;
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
}
