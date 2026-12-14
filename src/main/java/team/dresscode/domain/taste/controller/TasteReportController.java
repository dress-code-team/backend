package team.dresscode.domain.taste.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import team.dresscode.common.auth.CurrentUserProvider;
import team.dresscode.common.response.ApiResponse;
import team.dresscode.domain.taste.service.TasteReportService;
import team.dresscode.domain.taste.service.TasteReportService.ReportView;

@RestController
@SecurityRequirement(name = "bearer")
public class TasteReportController {
    private final CurrentUserProvider currentUser;
    private final TasteReportService reports;

    public TasteReportController(CurrentUserProvider currentUser, TasteReportService reports) {
        this.currentUser = currentUser;
        this.reports = reports;
    }

    public record ReportAccepted(long reportId, @Schema(allowableValues = "PENDING") String status) {}

    @GetMapping("/taste-reports/latest")
    @Operation(summary = "내 최근 성공 리포트 조회", description = "새 분석이 진행 중이거나 실패해도 이전 성공본을 반환합니다.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "COMMON200 성공 이력이 없으면 data는 null")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "AUTH401 로그인 필요",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    public ApiResponse<ReportView> latest() {
        return ApiResponse.ok(reports.latest(currentUser.currentUserId()));
    }

    @GetMapping("/taste-reports/{reportId}")
    @Operation(summary = "내 취향 분석 상태와 결과 조회",
            description = "recordCount는 접수 당시의 피팅 수입니다. SUCCEEDED 외에는 result가 null입니다.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "COMMON200")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "COMMON400 잘못된 ID 형식",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "AUTH401 로그인 필요",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "TASTE404 내 리포트를 찾을 수 없음",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    public ApiResponse<ReportView> get(@PathVariable long reportId) {
        return ApiResponse.ok(reports.get(currentUser.currentUserId(), reportId));
    }

    @PostMapping("/taste-reports")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "취향 리포트 생성 요청", description = "접수 시점의 내 피팅 기록을 분석합니다. 한 벌부터 요청할 수 있습니다.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "202", description = "COMMON202")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "TASTE4002 피팅 기록 없음",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "AUTH401 로그인 필요",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "TASTE409 분석 진행 중",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    public ApiResponse<ReportAccepted> create() {
        long id = reports.request(currentUser.currentUserId());
        return ApiResponse.accepted("리포트 생성을 시작했습니다.", new ReportAccepted(id, "PENDING"));
    }
}
