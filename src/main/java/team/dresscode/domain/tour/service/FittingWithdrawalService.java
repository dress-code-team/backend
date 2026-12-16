package team.dresscode.domain.tour.service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import team.dresscode.domain.tour.repository.FittingCleanupRepository;
import team.dresscode.domain.tour.repository.FittingWithdrawalRepository;

@Service
public class FittingWithdrawalService {
    private final FittingWithdrawalRepository fittings;
    private final FittingCleanupRepository cleanup;

    FittingWithdrawalService(FittingWithdrawalRepository fittings, FittingCleanupRepository cleanup) {
        this.fittings = fittings;
        this.cleanup = cleanup;
    }

    /** 피팅 기록과 사진을 지우고, 사진과 함께 지울 파일을 정리 대기열에 넣는다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteAll(long userId, List<String> otherFileKeys) {
        var keys = new ArrayList<>(fittings.photoKeys(userId));
        keys.addAll(otherFileKeys);
        cleanup.enqueue(keys);
        fittings.deleteAll(userId);
    }
}
