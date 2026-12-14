package team.dresscode.domain.design.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.random.RandomGenerator;

import team.dresscode.domain.design.repository.DressDesign;

/**
 * 기본 이미지 중에서 선택지가 다양하게 섞이도록 고른다.
 * 첫 장은 무작위로, 다음 장부터는 이미 고른 이미지들과 태그가 가장 덜 겹치는 이미지를 고른다.
 * 덜 겹치는 정도가 같으면 그 안에서 무작위로 골라 호출할 때마다 구성이 달라진다.
 */
final class CuratedDesignSelector {
    /** 전체 스타일은 한눈에 가장 크게 달라 보여서 겹칠 때 더 크게 센다. */
    private static final int SILHOUETTE_WEIGHT = 3;

    private CuratedDesignSelector() {
    }

    /** candidates가 limit보다 적으면 있는 만큼만 돌려준다. */
    static List<DressDesign> select(List<DressDesign> candidates, int limit, RandomGenerator random) {
        var remaining = new ArrayList<>(candidates);
        var selected = new ArrayList<DressDesign>();
        var pickedCountByTagId = new HashMap<Long, Integer>();
        while (selected.size() < limit && !remaining.isEmpty()) {
            var leastOverlapping = new ArrayList<DressDesign>();
            var leastOverlap = Integer.MAX_VALUE;
            for (var candidate : remaining) {
                var overlap = candidate.getTagIdsByCategory().entrySet().stream()
                        .mapToInt(tag -> pickedCountByTagId.getOrDefault(tag.getValue(), 0)
                                * ("SILHOUETTE".equals(tag.getKey()) ? SILHOUETTE_WEIGHT : 1))
                        .sum();
                if (overlap < leastOverlap) {
                    leastOverlap = overlap;
                    leastOverlapping.clear();
                }
                if (overlap == leastOverlap) {
                    leastOverlapping.add(candidate);
                }
            }
            var picked = leastOverlapping.get(random.nextInt(leastOverlapping.size()));
            remaining.remove(picked);
            selected.add(picked);
            picked.getTagIdsByCategory().values().forEach(tagId -> pickedCountByTagId.merge(tagId, 1, Integer::sum));
        }
        return selected;
    }
}
