package team.dresscode.domain.tour.controller.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record FittingCreated(long fittingId, long sequenceNo, String name, String shopName,
        int rating, @Schema(types = {"integer", "null"}) Integer matchPercent,
        int matchedCount, int comparedCount) {
}
