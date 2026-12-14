package team.dresscode.domain.tour.controller.dto;

import java.util.List;

public record FittingDetail(FittingSummary summary, String freeText, String likedText, String dislikedText,
        Long designId, String imageUrl, List<Long> photoMediaIds, List<Comparison> comparisons) {
    public record Comparison(String categoryCode, Long baseTagId, String baseLabel,
            Long fittingTagId, String fittingLabel, MatchStatus status) {}

    public enum MatchStatus { MATCH, DIFFERENT, EXCLUDED }
}
