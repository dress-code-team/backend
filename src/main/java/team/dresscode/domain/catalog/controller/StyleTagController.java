package team.dresscode.domain.catalog.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import team.dresscode.common.response.ApiResponse;
import team.dresscode.domain.catalog.controller.dto.StyleTagsResponse;
import team.dresscode.domain.catalog.service.StyleTagService;

@RestController
class StyleTagController {
    private final StyleTagService styleTags;

    StyleTagController(StyleTagService styleTags) {
        this.styleTags = styleTags;
    }

    @GetMapping("/style-tags")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "태그 사전 조회")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "COMMON200",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
            description = "COMMON400: 없는 분류 코드",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
            description = "AUTH401, AUTH4011, AUTH4012",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    ApiResponse<StyleTagsResponse> find(@RequestParam(required = false) String categoryCode) {
        var categories = styleTags.find(categoryCode).stream()
                .map(it -> new StyleTagsResponse.Category(it.category().name(), it.category().label(),
                        it.category().description(), it.tags().stream()
                                .map(tag -> new StyleTagsResponse.Tag(tag.tagId(), tag.code(), tag.label(),
                                        tag.help()))
                                .toList()))
                .toList();
        return ApiResponse.ok("요청에 성공했습니다.", new StyleTagsResponse(categories));
    }
}
