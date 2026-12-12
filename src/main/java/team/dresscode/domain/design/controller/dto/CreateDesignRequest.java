package team.dresscode.domain.design.controller.dto;

import java.util.List;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import team.dresscode.domain.design.repository.DesignUsage;

public record CreateDesignRequest(
        @NotNull(message = "usage는 필수입니다.") DesignUsage usage,
        List<Long> tagIds,
        @Size(max = 100, message = "기타 글은 100자 이내로 입력해야 합니다.") String freeText) {
}
