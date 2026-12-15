package team.dresscode.domain.tour.controller;

import java.security.Principal;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import team.dresscode.common.response.ApiResponse;
import team.dresscode.domain.tour.controller.dto.FittingUpdated;
import team.dresscode.domain.tour.controller.dto.UpdateFittingRequest;
import team.dresscode.domain.tour.service.FittingService;

@RestController
@RequestMapping("/fittings/{fittingId}")
@SecurityRequirement(name = "bearer")
@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "AUTH401",
        content = @Content(schema = @Schema(implementation = ApiResponse.class)))
public class FittingMutationController {
    private final FittingService service;

    public FittingMutationController(FittingService service) {
        this.service = service;
    }

    @PatchMapping
    @Operation(summary = "내 피팅 기록 부분 수정")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "COMMON200")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "COMMON400 또는 TOUR4001",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "TOUR404 또는 DESIGN404",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    public ApiResponse<FittingUpdated> update(Principal principal, @PathVariable long fittingId,
            @Valid @RequestBody UpdateFittingRequest request) {
        var updated = service.update(FittingController.ownerId(principal), fittingId, request);
        return ApiResponse.ok("드레스 기록을 수정했습니다.", updated);
    }

    @DeleteMapping
    @Operation(summary = "내 피팅 기록과 첨부 삭제")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "COMMON200")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "TOUR404",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    public ApiResponse<Void> delete(Principal principal, @PathVariable long fittingId) {
        service.delete(FittingController.ownerId(principal), fittingId);
        return ApiResponse.ok("드레스 기록을 삭제했습니다.", null);
    }
}
