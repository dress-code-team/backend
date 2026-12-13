package team.dresscode.domain.design.controller.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import team.dresscode.domain.design.repository.DesignKind;
import team.dresscode.domain.design.repository.DesignUsage;
import team.dresscode.domain.design.service.DesignResult;

public record DesignResponse(Long designId, DesignKind kind, DesignUsage usage, List<Tag> tags,
        @Schema(types = {"string", "null"}, description = "기타 글. 없으면 null") String freeText) {
    public record Tag(Long tagId, String categoryCode, String label) {
    }

    public static DesignResponse from(DesignResult result) {
        var tags = result.tags().stream()
                .map(tag -> new Tag(tag.tagId(), tag.categoryCode(), tag.label()))
                .toList();
        return new DesignResponse(result.designId(), result.kind(), result.usage(), tags, result.freeText());
    }
}
