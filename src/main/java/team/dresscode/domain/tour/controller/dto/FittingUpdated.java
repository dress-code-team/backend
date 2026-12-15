package team.dresscode.domain.tour.controller.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record FittingUpdated(long fittingId, String name, String shopName,
        int rating, @Schema(types = {"integer", "null"}) Integer matchPercent,
        int matchedCount, int comparedCount) {
}
