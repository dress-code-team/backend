package team.dresscode.domain.taste.service;

import java.time.Instant;
import java.util.List;

import team.dresscode.domain.taste.repository.Preference;

/** 좋아요, 싫어요 한 건. */
public record TasteFeedbackResult(long feedbackId, long designId, String imageUrl, Preference preference,
        Instant createdAt) {
    /** created가 true면 새로 저장한 것이고, false면 기존 평가를 덮어쓴 것이다. */
    public record Saved(TasteFeedbackResult feedback, boolean created) {
    }

    public record Page(List<TasteFeedbackResult> content, int page, int size, long totalElements, int totalPages) {
    }
}
