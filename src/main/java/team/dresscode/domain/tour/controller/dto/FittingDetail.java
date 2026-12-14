package team.dresscode.domain.tour.controller.dto;

import java.time.OffsetDateTime;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

public record FittingDetail(long fittingId, int rank, long sequenceNo, String name, String shopName,
        int rating, @Schema(types = {"integer", "null"}) Integer matchPercent,
        int matchedCount, int comparedCount,
        @Schema(types = {"string", "null"}) String freeText,
        @Schema(types = {"string", "null"}) String likedText,
        @Schema(types = {"string", "null"}) String dislikedText,
        @Schema(types = {"integer", "null"}, format = "int64") Long designId,
        @Schema(types = {"string", "null"}, description = "참고 이미지") String imageUrl,
        OffsetDateTime createdAt, List<Photo> photos, List<Comparison> comparisons) {

    public record Photo(long mediaId, @Schema(description = "본인 인증이 필요한 첨부 사진 주소") String url) {}

    public record Comparison(String categoryCode, String categoryLabel,
            @Schema(types = {"integer", "null"}, format = "int64") Long baseTagId,
            @Schema(types = {"string", "null"}) String baseTagLabel,
            @Schema(types = {"integer", "null"}, format = "int64") Long tagId,
            @Schema(types = {"string", "null"}) String tagLabel,
            MatchResult result) {}

    public enum MatchResult { MATCH, DIFF, SKIPPED }
}
