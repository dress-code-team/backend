package team.dresscode.domain.tour.controller.dto;

import java.math.BigDecimal;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;

public record CreateFittingRequest(
        @NotBlank String shopName,
        List<Long> tagIds,
        @Size(max = 100) String freeText,
        @NotNull @Min(1) @Max(5) @Digits(integer = 1, fraction = 0)
        @Schema(type = "integer", minimum = "1", maximum = "5") BigDecimal rating,
        String likedText,
        String dislikedText,
        Long designId,
        List<@NotNull @Positive Long> photoMediaIds) {
}
