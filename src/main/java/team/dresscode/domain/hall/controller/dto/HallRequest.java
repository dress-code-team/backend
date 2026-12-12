package team.dresscode.domain.hall.controller.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record HallRequest(
        @Schema(allowableValues = {"BRIGHT", "DARK", "OUTDOOR"})
        @NotNull @Pattern(regexp = "BRIGHT|DARK|OUTDOOR") String mood,
        @Schema(allowableValues = {"SMALL", "MEDIUM", "LARGE"})
        @NotNull @Pattern(regexp = "SMALL|MEDIUM|LARGE") String size,
        @Schema(types = {"string", "null"}, description = "100자 이하") String name) {}
