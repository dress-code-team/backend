package team.dresscode.domain.design.controller.dto;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import team.dresscode.domain.design.repository.DesignKind;
import team.dresscode.domain.design.repository.DesignUsage;
import team.dresscode.domain.design.service.DesignDetail;

public record DesignDetailResponse(Long designId, DesignKind kind,
        // enum으로 두면 문서의 허용 값에 null이 빠져, 문자열로 적고 값은 설명에 둔다.
        @Schema(types = {"string", "null"}, implementation = String.class,
                description = "BASE 또는 FITTING. 기본 이미지(CURATED)는 null") DesignUsage usage,
        @Schema(types = {"string", "null"}, description = "빌더 입력은 null") String imageUrl,
        @Schema(types = {"integer", "null"}, format = "int64",
                description = "생성된 이미지를 만든 빌더 입력의 ID. 생성된 이미지가 아니면 null") Long inputDesignId,
        @Schema(description = "생성된 이미지는 빌더 입력에서 고른 태그") List<DesignResponse.Tag> tags,
        @Schema(types = {"string", "null"}, description = "기타 글. 없으면 null") String freeText,
        @Schema(format = "date-time") OffsetDateTime createdAt,
        @Schema(types = {"integer", "null"}, format = "int32",
                description = "기본 시안을 앞으로 더 만들 수 있는 횟수. 목록 조회이거나 만들어진 기본 시안이 아니면 null") Integer remainingGenerations) {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    public static DesignDetailResponse from(DesignDetail design) {
        return from(design, null);
    }

    public static DesignDetailResponse from(DesignDetail design, Integer remainingGenerations) {
        var tags = design.tags().stream()
                .map(tag -> new DesignResponse.Tag(tag.tagId(), tag.categoryCode(), tag.label()))
                .toList();
        return new DesignDetailResponse(design.designId(), design.kind(), design.usage(), design.imageUrl(),
                design.inputDesignId(), tags, design.freeText(), design.createdAt().atZone(SEOUL).toOffsetDateTime(),
                remainingGenerations);
    }
}
