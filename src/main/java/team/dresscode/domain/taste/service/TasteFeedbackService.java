package team.dresscode.domain.taste.service;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import team.dresscode.common.response.ApiException;
import team.dresscode.common.response.ErrorCode;
import team.dresscode.common.storage.ImageStorage;
import team.dresscode.domain.catalog.service.TagCategory;
import team.dresscode.domain.design.service.StyleTag;
import team.dresscode.domain.design.service.StyleTagReader;
import team.dresscode.domain.member.service.MemberLock;
import team.dresscode.domain.taste.repository.Preference;
import team.dresscode.domain.taste.repository.TasteFeedbackRepository;
import team.dresscode.domain.taste.repository.TasteFeedbackRepository.Feedback;
import team.dresscode.domain.taste.repository.TasteFeedbackRepository.TagCount;

/** 취향 탐색에서 누른 좋아요, 싫어요를 저장하고 모은다. */
@Service
public class TasteFeedbackService {
    public static final int MAX_PAGE_SIZE = 50;

    private final TasteFeedbackRepository feedbacks;
    private final StyleTagReader styleTags;
    private final ImageStorage storage;
    private final MemberLock members;

    TasteFeedbackService(TasteFeedbackRepository feedbacks, StyleTagReader styleTags, ImageStorage storage,
            MemberLock members) {
        this.feedbacks = feedbacks;
        this.styleTags = styleTags;
        this.storage = storage;
        this.members = members;
    }

    /**
     * 같은 이미지에 다시 보내면 덮어쓴다. 기본 이미지(CURATED)에만 남길 수 있다.
     * 탈퇴가 먼저 끝났으면 저장하지 않고 401 AUTH4012를 낸다.
     */
    @Transactional
    public TasteFeedbackResult.Saved save(long userId, long designId, Preference preference) {
        if (!members.hold(userId)) {
            throw new ApiException(ErrorCode.AUTH4012);
        }
        if (!feedbacks.isCuratedDesign(designId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "TASTE404", "기본 이미지를 찾을 수 없습니다.");
        }
        var created = false;
        if (!feedbacks.update(userId, designId, preference)) {
            try {
                feedbacks.insert(userId, designId, preference);
                created = true;
            } catch (DuplicateKeyException e) {
                // 같은 이미지에 거의 동시에 두 번 보낸 경우. 먼저 들어간 평가를 덮어쓴다.
                feedbacks.update(userId, designId, preference);
            }
        }
        var saved = feedbacks.find(userId, designId).orElseThrow();
        return new TasteFeedbackResult.Saved(result(saved), created);
    }

    /** 최근에 누른 것부터. preference가 null이면 전체다. */
    @Transactional(readOnly = true)
    public TasteFeedbackResult.Page find(long userId, Preference preference, int page, int size) {
        if (page < 0) {
            throw ApiException.badRequest("page는 0 이상이어야 합니다.");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw ApiException.badRequest("size는 1 이상 " + MAX_PAGE_SIZE + " 이하여야 합니다.");
        }
        if ((long) page * size > Integer.MAX_VALUE) {
            throw ApiException.badRequest("page가 너무 큽니다.");
        }
        var total = feedbacks.count(userId, preference);
        var content = feedbacks.findRecent(userId, preference, size, (long) page * size).stream()
                .map(this::result)
                .toList();
        return new TasteFeedbackResult.Page(content, page, size, total, (int) ((total + size - 1) / size));
    }

    /**
     * 분류마다 (좋아요 수 - 싫어요 수)가 1 이상이면서 가장 높은 태그를 미리 채울 태그로 고른다.
     * 가장 높은 태그가 둘 이상이면 그중 가장 최근에 좋아요를 누른 태그를 고르고, 모두 0 이하면 고르지 않는다.
     * 탐색 이미지는 태그가 서로 겹치지 않게 나와서 동점이 흔하다. 저장하지 않고 호출할 때 계산한다.
     */
    @Transactional(readOnly = true)
    public TasteSummary summarize(long userId) {
        var counts = feedbacks.countByTag(userId);
        var categories = Arrays.stream(TagCategory.values())
                .map(category -> category(category.name(), counts))
                .toList();
        return new TasteSummary(feedbacks.count(userId, null), categories);
    }

    private TasteSummary.Category category(String categoryCode, List<TagCount> counts) {
        var inCategory = counts.stream()
                .filter(count -> count.categoryCode().equals(categoryCode))
                .sorted(Comparator.comparingInt(TasteFeedbackService::score).reversed()
                        .thenComparing(TagCount::likeCount, Comparator.reverseOrder())
                        .thenComparing(TagCount::tagId))
                .toList();
        // 목록은 점수, 좋아요 수, 태그 ID 순이라 시각까지 같으면 앞에 있는 태그가 남는다.
        Long suggested = null;
        if (!inCategory.isEmpty() && score(inCategory.get(0)) > 0) {
            int highest = score(inCategory.get(0));
            var latest = inCategory.get(0);
            for (var count : inCategory) {
                if (score(count) == highest && count.lastLikedMicros() > latest.lastLikedMicros()) {
                    latest = count;
                }
            }
            suggested = latest.tagId();
        }
        var tags = inCategory.stream()
                .map(count -> new TasteSummary.Tag(count.tagId(),
                        styleTags.findById(count.tagId()).map(StyleTag::label).orElse(null),
                        count.likeCount(), count.dislikeCount()))
                .toList();
        return new TasteSummary.Category(categoryCode, suggested, tags);
    }

    private static int score(TagCount count) {
        return count.likeCount() - count.dislikeCount();
    }

    private TasteFeedbackResult result(Feedback feedback) {
        return new TasteFeedbackResult(feedback.feedbackId(), feedback.designId(),
                storage.urlOf(feedback.imageKey()), feedback.preference(), feedback.createdAt());
    }
}
