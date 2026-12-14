package team.dresscode.domain.tour.controller.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record FittingSummary(long fittingId, int rank, long sequenceNo, String name, String shopName,
        int rating, @Schema(types = {"integer", "null"}) Integer matchPercent,
        int matchedCount, int comparedCount,
        @Schema(types = {"string", "null"}, description = "참고 이미지 또는 첫 첨부 사진. 첨부 사진은 본인 인증 필요")
        String imageUrl) {
}
