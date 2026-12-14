package team.dresscode.domain.tour.service;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import team.dresscode.common.response.ApiException;
import team.dresscode.common.storage.ImageStorage;
import team.dresscode.domain.design.service.LatestBaseDesignTags;
import team.dresscode.domain.design.service.StyleTag;
import team.dresscode.domain.design.service.StyleTagReader;
import team.dresscode.domain.tour.controller.dto.FittingDetail;
import team.dresscode.domain.tour.controller.dto.FittingDetail.Comparison;
import team.dresscode.domain.tour.controller.dto.FittingDetail.MatchStatus;
import team.dresscode.domain.tour.controller.dto.FittingSummary;
import team.dresscode.domain.tour.repository.FittingRepository;
import team.dresscode.domain.tour.repository.FittingRepository.Entry;

@Service
@Transactional(readOnly = true)
public class FittingQueryService {
    private static final List<String> CATEGORIES = List.of(
            "SILHOUETTE", "MATERIAL", "NECKLINE", "SHOULDER", "WAIST", "EMBELLISHMENT");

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
        FittingSummary summary(int rank) {
            return new FittingSummary(entry.id(), rank, entry.number(), entry.number() + "번 드레스",
                    entry.shop(), entry.rating(), match.percent(), match.matchedCount(), match.comparedCount());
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
        return IntStream.range(0, ranked.size()).mapToObj(i -> ranked.get(i).summary(i + 1)).toList();
    }

    public FittingDetail detail(long owner, long id) {
        var evaluation = fittings.evaluation(owner, id).orElseThrow(FittingQueryService::notFound);
        var base = comparisonBase(owner);
        var ranked = ranking(owner, base);
        for (int i = 0; i < ranked.size(); i++) {
            var item = ranked.get(i);
            if (item.entry().id() == id) {
                var comparisons = CATEGORIES.stream().map(category -> compare(category,
                        base.get(category), item.entry().tags().get(category))).toList();
                return new FittingDetail(item.summary(i + 1), evaluation.freeText(), evaluation.liked(),
                        evaluation.disliked(), evaluation.designId(),
                        evaluation.imageKey() == null ? null : storage.urlOf(evaluation.imageKey()),
                        fittings.photoIds(owner, id), comparisons);
            }
        }
        throw notFound();
    }

    // 기본 시안이 없어도 기록은 보여 주고 여섯 분류 모두 비교에서 제외한다.
    private Map<String, Long> comparisonBase(long owner) {
        var base = baseTags.forUser(owner);
        return base == null ? Map.of() : base;
    }

    private Comparison compare(String category, Long base, Long fitting) {
        MatchStatus status = base == null || fitting == null ? MatchStatus.EXCLUDED
                : base.equals(fitting) ? MatchStatus.MATCH : MatchStatus.DIFFERENT;
        return new Comparison(category, base, label(base), fitting, label(fitting), status);
    }

    private String label(Long id) {
        return id == null ? null : tags.findById(id).map(StyleTag::label).orElse(null);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "TOUR404", "피팅 기록을 찾을 수 없습니다.");
    }
}
