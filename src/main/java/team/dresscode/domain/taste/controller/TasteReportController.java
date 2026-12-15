package team.dresscode.domain.taste.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import team.dresscode.common.auth.CurrentUserProvider;
import team.dresscode.common.response.ApiResponse;
import team.dresscode.domain.taste.service.TasteReportService;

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
