package team.dresscode.domain.taste.service;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import team.dresscode.common.response.ApiException;
import team.dresscode.common.storage.ImageStorage;
import team.dresscode.domain.taste.repository.Preference;
import team.dresscode.domain.taste.repository.TasteFeedbackRepository;
import team.dresscode.domain.taste.repository.TasteFeedbackRepository.Feedback;

/** 취향 탐색에서 누른 좋아요, 싫어요를 저장하고 조회한다. */
@Service
public class TasteFeedbackService {
    public static final int MAX_PAGE_SIZE = 50;

    private final TasteFeedbackRepository feedbacks;
    private final ImageStorage storage;

    TasteFeedbackService(TasteFeedbackRepository feedbacks, ImageStorage storage) {
        this.feedbacks = feedbacks;
        this.storage = storage;
    }

    /** 같은 이미지에 다시 보내면 덮어쓴다. 기본 이미지(CURATED)에만 남길 수 있다. */
    @Transactional
    public TasteFeedbackResult.Saved save(long userId, long designId, Preference preference) {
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

    private TasteFeedbackResult result(Feedback feedback) {
        return new TasteFeedbackResult(feedback.feedbackId(), feedback.designId(),
                storage.urlOf(feedback.imageKey()), feedback.preference(), feedback.createdAt());
    }
}
