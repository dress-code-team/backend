package team.dresscode.domain.design.service;

import java.time.Instant;
import java.util.List;

import team.dresscode.domain.design.repository.DesignKind;
import team.dresscode.domain.design.repository.DesignUsage;

/**
 * 디자인 한 건. 생성된 이미지의 태그와 기타 글은 그 이미지를 만든 빌더 입력(inputDesignId)의 것이다.
 * 빌더 입력은 imageUrl이, 생성된 이미지가 아닌 디자인은 inputDesignId가 null이다.
 */
public record DesignDetail(Long designId, DesignKind kind, DesignUsage usage, String imageUrl, Long inputDesignId,
        List<StyleTag> tags, String freeText, Instant createdAt) {
}
