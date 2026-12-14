package team.dresscode.domain.media.controller.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record MediaUploaded(long mediaId, @Schema(description = "본인 인증이 필요한 사진 주소") String url) {}
