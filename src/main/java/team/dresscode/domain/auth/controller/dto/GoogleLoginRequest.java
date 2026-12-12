package team.dresscode.domain.auth.controller.dto;

import jakarta.validation.constraints.NotBlank;

public record GoogleLoginRequest(@NotBlank String code, @NotBlank String redirectUri) {}
