package team.dresscode.domain.taste.controller.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import team.dresscode.domain.taste.service.TasteSummary;

public record FeedbackSummaryResponse(
        @Schema(description = "취합에 쓴 평가 수") long feedbackCount,
        @Schema(description = "여섯 분류가 항상 같은 순서로 나온다") List<Category> categories) {
    @Schema(name = "FeedbackSummaryCategory")
    public record Category(String categoryCode,
            @Schema(types = {"integer", "null"}, format = "int64",
                    description = "미리 채울 태그. 정할 수 없으면 null이고 화면은 \"모르겠음\"으로 둔다") Long suggestedTagId,
            @Schema(description = "평가한 이미지에 나온 태그만 있다") List<Tag> tags) {
    }

    @Schema(name = "FeedbackSummaryTag")
    public record Tag(long tagId, String label, int likeCount, int dislikeCount) {
    }

    public static FeedbackSummaryResponse from(TasteSummary summary) {
        var categories = summary.categories().stream()
                .map(category -> new Category(category.categoryCode(), category.suggestedTagId(),
                        category.tags().stream()
                                .map(tag -> new Tag(tag.tagId(), tag.label(), tag.likeCount(), tag.dislikeCount()))
                                .toList()))
                .toList();
        return new FeedbackSummaryResponse(summary.feedbackCount(), categories);
    }
}
