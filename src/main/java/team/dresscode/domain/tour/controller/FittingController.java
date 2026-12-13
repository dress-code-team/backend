package team.dresscode.domain.tour.controller;

import java.security.Principal;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import team.dresscode.common.response.ApiException;
import team.dresscode.common.response.ApiResponse;
import team.dresscode.domain.tour.controller.dto.CreateFittingRequest;
import team.dresscode.domain.tour.controller.dto.FittingCreated;
import team.dresscode.domain.tour.service.FittingService;

@RestController
@SecurityRequirement(name = "bearer")
public class FittingController {
    private final FittingService service;

    public FittingController(FittingService service) {
        this.service = service;
    }

    @PostMapping("/me/fittings")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "피팅 한 벌과 평가 저장")
    @ApiResponses({
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "COMMON201"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "COMMON400 또는 TOUR4001",
                content = @Content(schema = @Schema(implementation = ApiResponse.class))),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "AUTH401",
                content = @Content(schema = @Schema(implementation = ApiResponse.class))),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "DESIGN404",
                content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    public ApiResponse<FittingCreated> create(Principal principal, @Valid @RequestBody CreateFittingRequest request) {
        long owner = ownerId(principal);
        return new ApiResponse<>(true, "COMMON201", "드레스를 기록했습니다.", service.create(owner, request));
    }

    // The login provider supplies the internal user ID as the authenticated principal name.
    private static long ownerId(Principal principal) {
        if (principal != null) {
            try {
                long id = Long.parseLong(principal.getName());
                if (id > 0) {
                    return id;
                }
            } catch (NumberFormatException ignored) {
                // An unrecognised principal has no fitting ownership.
            }
        }
        throw new ApiException(HttpStatus.UNAUTHORIZED, "AUTH401", "로그인이 필요합니다.");
    }
}
