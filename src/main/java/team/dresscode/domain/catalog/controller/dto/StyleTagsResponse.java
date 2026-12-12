package team.dresscode.domain.catalog.controller.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

public record StyleTagsResponse(List<Category> categories) {
    public record Category(String categoryCode, String label,
            @Schema(types = {"string", "null"}) String description, List<Tag> tags) {}

    public record Tag(long tagId, String code, String label,
            @Schema(types = {"string", "null"}) String description) {}
}
