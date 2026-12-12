package team.dresscode.domain.tour.service;

import java.util.Map;

public record FittingMatch(int matchedCount, int comparedCount) {
    public static FittingMatch compare(Map<String, Long> base, Map<String, Long> fitting) {
        int matched = 0;
        int compared = 0;
        for (var tag : fitting.entrySet()) {
            Long baseTag = base.get(tag.getKey());
            if (baseTag != null) {
                compared++;
                if (baseTag.equals(tag.getValue())) {
                    matched++;
                }
            }
        }
        return new FittingMatch(matched, compared);
    }

    public Integer percent() {
        return comparedCount == 0 ? null : Math.toIntExact(Math.round(100.0 * matchedCount / comparedCount));
    }
}
