package team.dresscode.domain.taste.controller.dto;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import team.dresscode.domain.taste.repository.Preference;
import team.dresscode.domain.taste.service.TasteFeedbackResult;

public record FeedbackListResponse(List<Item> content, int page, int size, long totalElements, int totalPages) {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    @Schema(name = "FeedbackListItem")
    public record Item(long feedbackId, long designId, String imageUrl, Preference preference,
            @Schema(format = "date-time", description = "처음 누른 시각") OffsetDateTime createdAt) {
    }

    public static FeedbackListResponse from(TasteFeedbackResult.Page page) {
        var content = page.content().stream()
                .map(feedback -> new Item(feedback.feedbackId(), feedback.designId(), feedback.imageUrl(),
                        feedback.preference(), feedback.createdAt().atZone(SEOUL).toOffsetDateTime()))
                .toList();
        return new FeedbackListResponse(content, page.page(), page.size(), page.totalElements(), page.totalPages());
    }
}
