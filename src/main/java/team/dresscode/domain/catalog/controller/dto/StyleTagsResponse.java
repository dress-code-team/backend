package team.dresscode.domain.catalog.controller.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

public record StyleTagsResponse(List<Category> categories) {
    // 디자인 응답의 Tag와 API 문서에서 합쳐지지 않게 스키마 이름을 따로 둔다.
    @Schema(name = "StyleTagCategory")
    public record Category(String categoryCode, String label,
            @Schema(types = {"string", "null"}) String description, List<Tag> tags) {}

    @Schema(name = "StyleTag")
    public record Tag(long tagId, String code, String label,
            @Schema(types = {"string", "null"}) String description) {}
}
