package team.dresscode.domain.design.controller.dto;

import java.time.OffsetDateTime;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import team.dresscode.domain.design.repository.DesignKind;
import team.dresscode.domain.design.repository.DesignUsage;
import team.dresscode.domain.design.service.DesignPage;

public record DesignListResponse(List<Item> content, int page, int size, long totalElements, int totalPages) {
    @Schema(name = "DesignListItem")
    public record Item(Long designId, DesignKind kind, DesignUsage usage, String imageUrl,
            @Schema(description = "이미지를 만들 때 빌더에서 고른 태그") List<DesignResponse.Tag> tags,
            @Schema(format = "date-time") OffsetDateTime createdAt) {
    }

    public static DesignListResponse from(DesignPage page) {
        var content = page.content().stream()
                .map(DesignDetailResponse::from)
                .map(design -> new Item(design.designId(), design.kind(), design.usage(), design.imageUrl(),
                        design.tags(), design.createdAt()))
                .toList();
        return new DesignListResponse(content, page.page(), page.size(), page.totalElements(), page.totalPages());
    }
}
