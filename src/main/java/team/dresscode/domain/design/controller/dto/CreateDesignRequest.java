package team.dresscode.domain.design.controller.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import team.dresscode.domain.design.repository.DesignUsage;

public record CreateDesignRequest(
        @NotNull(message = "usage는 필수입니다.") DesignUsage usage,
        List<Long> tagIds,
        @Schema(description = "기타 글. 100자 이내", maxLength = 100) String freeText) {
}
