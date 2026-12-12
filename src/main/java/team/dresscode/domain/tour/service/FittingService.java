package team.dresscode.domain.tour.service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import team.dresscode.common.response.ApiException;
import team.dresscode.domain.design.service.LatestBaseDesignTags;
import team.dresscode.domain.design.service.StyleTagReader;
import team.dresscode.domain.tour.controller.dto.CreateFittingRequest;
import team.dresscode.domain.tour.controller.dto.FittingCreated;
import team.dresscode.domain.tour.repository.FittingRepository;

@Service
public class FittingService {
    private final FittingRepository fittings;
    private final StyleTagReader tagReader;
    private final LatestBaseDesignTags baseTags;

    public FittingService(FittingRepository fittings, StyleTagReader tagReader, Optional<LatestBaseDesignTags> baseTags) {
        this.fittings = fittings;
        this.tagReader = tagReader;
        // 이미지 생성 작업(#9) 연동 전에는 비교 가능한 기본 시안이 없다.
        this.baseTags = baseTags.orElse(userId -> Map.of());
    }

    @Transactional
    public FittingCreated create(long owner, CreateFittingRequest request) {
        Map<String, Long> tags = resolveTags(request.tagIds());
        long number = fittings.nextNumber(owner).orElseThrow(
                () -> new ApiException(HttpStatus.UNAUTHORIZED, "AUTH401", "로그인이 필요합니다."));
        if (request.designId() != null && !fittings.canAttachDesign(owner, request.designId())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "DESIGN404", "연결할 참고 이미지를 찾을 수 없습니다.");
        }

        String shop = request.shopName().strip();
        int rating = request.rating().intValueExact();
        long id = fittings.insert(owner, number, shop, rating, request.freeText(),
                request.likedText(), request.dislikedText(), request.designId());
        tags.forEach((category, tagId) -> fittings.addTag(id, category, tagId));
        if (request.photoMediaIds() != null) {
            for (long photo : request.photoMediaIds()) {
                if (!fittings.claimPhoto(owner, id, photo)) {
                    throw ApiException.badRequest("첨부할 수 없는 사진입니다.");
                }
            }
        }
        var match = FittingMatch.compare(baseTags.forUser(owner), tags);
        return new FittingCreated(id, number, number + "번 드레스", shop, rating,
                match.percent(), match.matchedCount(), match.comparedCount());
    }

    private Map<String, Long> resolveTags(List<Long> ids) {
        var tags = new HashMap<String, Long>();
        if (ids == null) {
            return tags;
        }
        for (Long id : ids) {
            if (id == null) {
                throw invalidTags();
            }
            var tag = tagReader.findById(id).orElseThrow(FittingService::invalidTags);
            if (tags.putIfAbsent(tag.categoryCode(), id) != null) {
                throw invalidTags();
            }
        }
        return tags;
    }

    private static ApiException invalidTags() {
        return new ApiException(HttpStatus.BAD_REQUEST, "TOUR4001", "각 분류에서 유효한 태그 한 개까지 선택할 수 있습니다.");
    }
}
