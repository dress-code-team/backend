package team.dresscode.domain.taste.controller.dto;

import team.dresscode.domain.taste.repository.Preference;
import team.dresscode.domain.taste.service.TasteFeedbackResult;

public record FeedbackResponse(long feedbackId, long designId, Preference preference) {
    public static FeedbackResponse from(TasteFeedbackResult feedback) {
        return new FeedbackResponse(feedback.feedbackId(), feedback.designId(), feedback.preference());
    }
}
