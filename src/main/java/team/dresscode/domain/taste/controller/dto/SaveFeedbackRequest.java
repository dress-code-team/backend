package team.dresscode.domain.taste.controller.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import team.dresscode.domain.taste.repository.Preference;

public record SaveFeedbackRequest(
        @Schema(description = "기본 이미지의 디자인 ID") @NotNull(message = "designId는 필수입니다.") Long designId,
        @NotNull(message = "preference는 필수입니다.") Preference preference) {
}
