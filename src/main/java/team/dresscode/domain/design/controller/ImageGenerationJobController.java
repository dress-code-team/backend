package team.dresscode.domain.design.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import team.dresscode.common.auth.CurrentUserProvider;
import team.dresscode.common.response.ApiResponse;
import team.dresscode.domain.design.controller.dto.CreateImageGenerationJobRequest;
import team.dresscode.domain.design.controller.dto.ImageGenerationJobAcceptedResponse;
import team.dresscode.domain.design.controller.dto.ImageGenerationJobResponse;
import team.dresscode.domain.design.service.ImageGenerationService;

@RestController
@RequestMapping("/image-generation-jobs")
@SecurityRequirement(name = "bearer")
public class ImageGenerationJobController {
    private final ImageGenerationService service;
    private final CurrentUserProvider currentUser;

    public ImageGenerationJobController(ImageGenerationService service, CurrentUserProvider currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    /** 접수만 하고 바로 응답한다. 화면은 상태 조회를 몇 초 간격으로 다시 부른다. */
    @PostMapping
    @Operation(summary = "이미지 생성 요청")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "202", description = "요청 접수 (COMMON202)")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200",
            description = "같은 requestKey로 다시 보냈거나 같은 입력으로 만드는 중인 작업이 있음. 새로 만들지 않고 기존 작업을 돌려준다 (COMMON200)")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
            description = "DESIGN4003: 입력 디자인이 빌더 입력이 아님, COMMON400: 값이 없거나 같은 requestKey를 다른 입력에 씀, "
                    + "바탕 이미지가 생성 이미지가 아니거나 입력과 용도가 다름",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
            description = "DESIGN404: 입력 디자인이나 바탕 이미지가 없거나 내 것이 아님",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "429",
            description = "DESIGN429: 기본 시안을 만들 수 있는 횟수를 모두 씀",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    public ResponseEntity<ApiResponse<ImageGenerationJobAcceptedResponse>> create(
            @Valid @RequestBody CreateImageGenerationJobRequest request) {
        var requested = service.request(currentUser.currentUserId(), request.inputDesignId(), request.requestKey(),
                request.baseDesignId());
        var data = ImageGenerationJobAcceptedResponse.from(requested.job());
        return requested.created()
                ? ResponseEntity.status(HttpStatus.ACCEPTED).body(ApiResponse.accepted(data))
                : ResponseEntity.ok(ApiResponse.ok(data));
    }

    @GetMapping("/{jobId}")
    @Operation(summary = "이미지 생성 상태 조회")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200",
            description = "조회 성공. 작업이 실패해도 200이고 status로 구분한다 (COMMON200)")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
            description = "DESIGN404: 작업이 없거나 내 것이 아님",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    public ApiResponse<ImageGenerationJobResponse> get(@PathVariable Long jobId) {
        return ApiResponse.ok(ImageGenerationJobResponse.from(service.get(currentUser.currentUserId(), jobId)));
    }
}
