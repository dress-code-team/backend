package team.dresscode.domain.design.service;

import java.util.List;

import team.dresscode.domain.design.repository.DesignKind;
import team.dresscode.domain.design.repository.DesignUsage;

public record DesignResult(Long designId, DesignKind kind, DesignUsage usage, List<StyleTag> tags, String freeText) {
}
