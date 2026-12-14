package team.dresscode.domain.tour.controller.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record FittingSummary(long fittingId, int rank, long sequenceNo, String name, String shopName,
        int rating, @Schema(types = {"integer", "null"}) Integer matchPercent,
        int matchedCount, int comparedCount) {
}
