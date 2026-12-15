package team.dresscode.domain.taste.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import team.dresscode.common.auth.CurrentUserProvider;
import team.dresscode.common.response.ApiResponse;
import team.dresscode.domain.taste.controller.dto.FeedbackListResponse;
import team.dresscode.domain.taste.controller.dto.FeedbackResponse;
import team.dresscode.domain.taste.controller.dto.FeedbackSummaryResponse;
import team.dresscode.domain.taste.controller.dto.SaveFeedbackRequest;
import team.dresscode.domain.taste.repository.Preference;
import team.dresscode.domain.taste.service.TasteFeedbackService;

@RestController
@RequestMapping("/feedbacks")
@SecurityRequirement(name = "bearer")
public class TasteFeedbackController {
    private static final String SAVED = "저장했습니다.";

    private final TasteFeedbackService service;
    private final CurrentUserProvider currentUser;

    public TasteFeedbackController(TasteFeedbackService service, CurrentUserProvider currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @PostMapping
    @Operation(summary = "좋아요, 싫어요 저장", description = "같은 이미지에 다시 보내면 덮어쓴다.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "COMMON201: 새로 저장",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200",
            description = "COMMON200: 같은 이미지의 기존 평가를 덮어씀", useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
            description = "COMMON400: designId가 없거나 preference가 LIKE, DISLIKE가 아님",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "AUTH401, AUTH4011, AUTH4012",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404",
            description = "TASTE404: 없는 이미지이거나 기본 이미지가 아님",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    public ResponseEntity<ApiResponse<FeedbackResponse>> save(@Valid @RequestBody SaveFeedbackRequest request) {
        var saved = service.save(currentUser.currentUserId(), request.designId(), request.preference());
        var data = FeedbackResponse.from(saved.feedback());
        return saved.created()
                ? ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse<>(true, "COMMON201", SAVED, data))
                : ResponseEntity.ok(ApiResponse.ok(SAVED, data));
    }

    @GetMapping
    @Operation(summary = "좋아요, 싫어요 목록 조회", description = "내가 누른 좋아요, 싫어요를 최근에 누른 것부터 조회한다.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "COMMON200",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
            description = "COMMON400: preference가 LIKE, DISLIKE가 아님, page가 0 미만이거나 너무 큼, size가 1~50을 벗어남",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "AUTH401, AUTH4011, AUTH4012",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    public ApiResponse<FeedbackListResponse> list(
            @Parameter(description = "LIKE 또는 DISLIKE. 비우면 전체") @RequestParam(required = false) Preference preference,
            @Parameter(description = "0부터 시작") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "1~50") @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok("요청에 성공했습니다.", FeedbackListResponse.from(
                service.find(currentUser.currentUserId(), preference, page, size)));
    }

    /** 내 취향 확인 화면을 열 때 이 결과로 선택지를 미리 채운다. */
    @GetMapping("/summary")
    @Operation(summary = "취향 탐색 결과 조회",
            description = "좋아요, 싫어요를 분류별로 모은다. 분류마다 (좋아요 수 - 싫어요 수)가 1 이상이면서 가장 높은 태그가 "
                    + "suggestedTagId이다. 동점이면 그중 가장 최근에 좋아요를 누른 태그이고, 모두 0 이하면 null이다. "
                    + "저장하지 않고 호출할 때 계산한다.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200",
            description = "COMMON200. 평가가 하나도 없으면 feedbackCount가 0이고 모든 분류의 suggestedTagId가 null",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "AUTH401, AUTH4011, AUTH4012",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    public ApiResponse<FeedbackSummaryResponse> summary() {
        return ApiResponse.ok("요청에 성공했습니다.",
                FeedbackSummaryResponse.from(service.summarize(currentUser.currentUserId())));
    }
}
