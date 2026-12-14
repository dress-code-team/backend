package team.dresscode.domain.member.controller.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 생략하거나 null인 값은 바꾸지 않는다. */
public record UpdateMeRequest(
        @Schema(types = {"string", "null"}, description = "앞뒤 공백을 지운 뒤 1~20자. 줄바꿈 불가") String nickname,
        @Schema(types = {"boolean", "null"}, description = "용어 설명 기본값") Boolean terminologyEnabled) {}
