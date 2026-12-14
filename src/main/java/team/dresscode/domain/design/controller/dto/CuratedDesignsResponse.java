package team.dresscode.domain.design.controller.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import team.dresscode.domain.design.service.DesignDetail;

public record CuratedDesignsResponse(List<Item> designs) {
    @Schema(name = "CuratedDesign")
    public record Item(
            @Schema(description = "좋아요, 싫어요를 저장할 때 쓴다") Long designId,
            String imageUrl,
            @Schema(description = "이 이미지의 속성 태그") List<DesignResponse.Tag> tags) {
    }

    public static CuratedDesignsResponse from(List<DesignDetail> designs) {
        return new CuratedDesignsResponse(designs.stream()
                .map(DesignDetailResponse::from)
                .map(design -> new Item(design.designId(), design.imageUrl(), design.tags()))
                .toList());
    }
}
