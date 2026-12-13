package team.dresscode.domain.hall.controller.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record HallRequest(
        @Schema(allowableValues = {"BRIGHT", "DARK", "OUTDOOR"})
        @NotNull(message = "분위기를 선택해 주세요.")
        @Pattern(regexp = "BRIGHT|DARK|OUTDOOR", message = "분위기는 BRIGHT, DARK, OUTDOOR 중 하나여야 합니다.") String mood,
        @Schema(allowableValues = {"SMALL", "MEDIUM", "LARGE"})
        @NotNull(message = "크기를 선택해 주세요.")
        @Pattern(regexp = "SMALL|MEDIUM|LARGE", message = "크기는 SMALL, MEDIUM, LARGE 중 하나여야 합니다.") String size,
        @Schema(types = {"string", "null"}, description = "100자 이하. 생략하거나 null·공백이면 저장된 이름이 지워진다.") String name) {}
