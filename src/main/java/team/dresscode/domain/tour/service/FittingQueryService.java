package team.dresscode.domain.tour.service;

import java.time.ZoneId;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import team.dresscode.common.response.ApiException;
import team.dresscode.common.storage.ImageStorage;
import team.dresscode.domain.catalog.service.TagCategory;
import team.dresscode.domain.design.service.LatestBaseDesignTags;
import team.dresscode.domain.design.service.StyleTag;
import team.dresscode.domain.design.service.StyleTagReader;
import team.dresscode.domain.tour.controller.dto.FittingDetail;
import team.dresscode.domain.tour.controller.dto.FittingDetail.Comparison;
import team.dresscode.domain.tour.controller.dto.FittingDetail.MatchResult;
import team.dresscode.domain.tour.controller.dto.FittingSummary;
import team.dresscode.domain.tour.repository.FittingRepository;
import team.dresscode.domain.tour.repository.FittingRepository.Entry;

@Service
@Transactional(readOnly = true)
public class FittingQueryService {
    private final FittingRepository fittings;
    private final LatestBaseDesignTags baseTags;
    private final StyleTagReader tags;
    private final ImageStorage storage;

    public FittingQueryService(FittingRepository fittings, LatestBaseDesignTags baseTags,
            StyleTagReader tags, ImageStorage storage) {
        this.fittings = fittings;
        this.baseTags = baseTags;
        this.tags = tags;
        this.storage = storage;
    }

    private record Scored(Entry entry, FittingMatch match) {
        FittingSummary summary(int rank, String imageUrl) {
            return new FittingSummary(entry.id(), rank, entry.number(), entry.number() + "번 드레스",
                    entry.shop(), entry.rating(), match.percent(), match.matchedCount(), match.comparedCount(), imageUrl);
        }
    }

    // 같은 별점에서 비교 불가는 0% 뒤에 두고, 완전 동점은 고정 번호로 정한다.
    private List<Scored> ranking(long owner, Map<String, Long> base) {
        return fittings.findAll(owner).stream()
                .map(entry -> new Scored(entry, FittingMatch.compare(base, entry.tags())))
                .sorted(Comparator.comparingInt((Scored s) -> s.entry().rating()).reversed()
                        .thenComparing(s -> s.match().percent(), Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparingLong(s -> s.entry().number()))
                .toList();
    }

    public List<FittingSummary> list(long owner) {
        var ranked = ranking(owner, comparisonBase(owner));
        return IntStream.range(0, ranked.size()).mapToObj(i -> {
            var item = ranked.get(i);
            var entry = item.entry();
            String imageUrl = storage.urlOf(entry.imageKey());
            if (imageUrl == null && entry.firstPhotoId() != null) {
                imageUrl = photoUrl(entry.firstPhotoId());
            }
            return item.summary(i + 1, imageUrl);
        }).toList();
    }

    private String photoUrl(long mediaId) {
        return storage.urlOf("fittings/" + mediaId);
    }

    public record PhotoContent(Resource file, MediaType type) {}

    public PhotoContent photo(long owner, long mediaId) {
        var photo = fittings.photo(owner, mediaId).orElseThrow(FittingQueryService::notFound);
        if (photo.mimeType() == null || !List.of("image/jpeg", "image/png", "image/webp").contains(photo.mimeType())) {
            throw notFound();
        }
        var file = storage.readPhoto(photo.key()).orElseThrow(FittingQueryService::notFound);
        return new PhotoContent(file, MediaType.parseMediaType(photo.mimeType()));
    }

    public FittingDetail detail(long owner, long id) {
        var evaluation = fittings.evaluation(owner, id).orElseThrow(FittingQueryService::notFound);
        var base = comparisonBase(owner);
        var ranked = ranking(owner, base);
        for (int i = 0; i < ranked.size(); i++) {
            var item = ranked.get(i);
            if (item.entry().id() == id) {
                var entry = item.entry();
                var comparisons = Arrays.stream(TagCategory.values()).map(category -> compare(category,
                        base.get(category.name()), entry.tags().get(category.name()))).toList();
                var photos = fittings.photoIds(owner, id).stream()
                        .map(mediaId -> new FittingDetail.Photo(mediaId, photoUrl(mediaId))).toList();
                var summary = item.summary(i + 1, storage.urlOf(entry.imageKey()));
                return new FittingDetail(id, summary.rank(), summary.sequenceNo(), summary.name(),
                        summary.shopName(), summary.rating(), summary.matchPercent(), summary.matchedCount(),
                        summary.comparedCount(), evaluation.freeText(), evaluation.liked(), evaluation.disliked(),
                        evaluation.designId(), summary.imageUrl(),
                        evaluation.createdAt().atZone(ZoneId.of("Asia/Seoul")).toOffsetDateTime(), photos, comparisons);
            }
        }
        throw notFound();
    }

    // 기본 시안이 없어도 기록은 보여 주고 여섯 분류 모두 비교에서 제외한다.
    private Map<String, Long> comparisonBase(long owner) {
        var base = baseTags.forUser(owner);
        return base == null ? Map.of() : base;
    }

    private Comparison compare(TagCategory category, Long base, Long fitting) {
        MatchResult result = base == null || fitting == null ? MatchResult.SKIPPED
                : base.equals(fitting) ? MatchResult.MATCH : MatchResult.DIFF;
        return new Comparison(category.name(), category.label(), base, label(base), fitting, label(fitting), result);
    }

    private String label(Long id) {
        return id == null ? null : tags.findById(id).map(StyleTag::label).orElse(null);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "TOUR404", "피팅 기록을 찾을 수 없습니다.");
    }
}
