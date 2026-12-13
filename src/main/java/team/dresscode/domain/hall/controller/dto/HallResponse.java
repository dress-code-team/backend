package team.dresscode.domain.hall.controller.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** hallId는 사용자당 홀이 하나라서 user_id 값이다. */
public record HallResponse(long hallId, String mood, String size,
        @Schema(types = {"string", "null"}) String name) {}
