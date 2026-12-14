package team.dresscode.domain.taste.service;

import java.util.List;

/** 좋아요, 싫어요를 분류별로 모은 결과. */
public record TasteSummary(long feedbackCount, List<Category> categories) {
    /** suggestedTagId는 내 취향 확인 화면에 미리 채울 태그다. 정할 수 없으면 null이다. */
    public record Category(String categoryCode, Long suggestedTagId, List<Tag> tags) {
    }

    public record Tag(long tagId, String label, int likeCount, int dislikeCount) {
    }
}
