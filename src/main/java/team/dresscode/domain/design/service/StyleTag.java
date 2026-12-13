package team.dresscode.domain.design.service;

/** 빌더 선택지 하나. 분류(categoryCode)마다 최대 하나만 고를 수 있다. */
public record StyleTag(Long tagId, String categoryCode, String code, String label) {
}
