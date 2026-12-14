package team.dresscode.domain.tour.controller;

import java.security.Principal;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.validation.Valid;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import team.dresscode.common.response.ApiException;
import team.dresscode.common.response.ApiResponse;
import team.dresscode.domain.tour.controller.dto.CreateFittingRequest;
import team.dresscode.domain.tour.controller.dto.FittingCreated;
import team.dresscode.domain.tour.controller.dto.FittingDetail;
import team.dresscode.domain.tour.controller.dto.FittingList;
import team.dresscode.domain.tour.service.FittingQueryService;
import team.dresscode.domain.tour.service.FittingService;

@RestController
@SecurityRequirement(name = "bearer")
public class FittingController {
    private final FittingService service;

    private final FittingQueryService queries;

    public FittingController(FittingService service, FittingQueryService queries) {
        this.service = service;
        this.queries = queries;
    }

    @GetMapping("/me/fittings")
    @Operation(summary = "내 드레스 순위", description = "별점과 일치율 내림차순, 비교 불가는 같은 별점의 마지막, 동점은 번호 오름차순")
    @ApiResponses({
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "COMMON200"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "AUTH401",
                content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    public ApiResponse<FittingList> list(Principal principal) {
        return ApiResponse.ok(new FittingList(queries.list(ownerId(principal))));
    }

    @GetMapping("/fittings/{fittingId}")
    @Operation(summary = "내 피팅 상세와 기본 시안 비교")
    @ApiResponses({
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "COMMON200"),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "COMMON400",
                content = @Content(schema = @Schema(implementation = ApiResponse.class))),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "AUTH401",
                content = @Content(schema = @Schema(implementation = ApiResponse.class))),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "TOUR404",
                content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    public ApiResponse<FittingDetail> detail(Principal principal, @PathVariable long fittingId) {
        return ApiResponse.ok(queries.detail(ownerId(principal), fittingId));
    }

    @GetMapping("/files/fittings/{mediaId}")
    @Operation(summary = "내 피팅 첨부 사진 조회")
    @ApiResponses({
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "COMMON400",
                content = @Content(schema = @Schema(implementation = ApiResponse.class))),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "첨부 사진",
                content = {@Content(mediaType = "image/jpeg"), @Content(mediaType = "image/png"),
                        @Content(mediaType = "image/webp")}),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "AUTH401",
                content = @Content(schema = @Schema(implementation = ApiResponse.class))),
        @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "TOUR404",
                content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    })
    public ResponseEntity<Resource> photo(Principal principal, @PathVariable long mediaId) {
        var photo = queries.photo(ownerId(principal), mediaId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(photo.type()).body(photo.file());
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
