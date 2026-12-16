package team.dresscode.domain.member.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import team.dresscode.common.response.ApiException;
import team.dresscode.common.response.ErrorCode;
import team.dresscode.domain.design.service.OwnedDesignImages;
import team.dresscode.domain.member.repository.UserRepository;
import team.dresscode.domain.tour.service.FittingFileCleanup;
import team.dresscode.domain.tour.service.FittingWithdrawalService;

@Service
public class WithdrawalService {
    private static final Logger log = LoggerFactory.getLogger(WithdrawalService.class);

    private final UserRepository users;
    private final OwnedDesignImages designImages;
    private final FittingWithdrawalService fittings;
    private final FittingFileCleanup fileCleanup;
    private final TransactionTemplate transaction;

    WithdrawalService(UserRepository users, OwnedDesignImages designImages, FittingWithdrawalService fittings,
            FittingFileCleanup fileCleanup, TransactionTemplate transaction) {
        this.users = users;
        this.designImages = designImages;
        this.fittings = fittings;
        this.fileCleanup = fileCleanup;
        this.transaction = transaction;
    }

    public void withdraw(long userId) {
        transaction.executeWithoutResult(status -> {
            // 가장 먼저 잠가야 잠금을 기다리는 동안 저장된 사진과 생성 결과까지 읽는다(REPEATABLE READ).
            if (!users.lock(userId)) {
                throw new ApiException(ErrorCode.AUTH4012);
            }
            // 피팅 기록·사진은 users를 가리키는 FK에 cascade가 없어(V5:26, V5:36) 회원보다 먼저 지운다.
            // 나머지(세션 V4, 홀 V6, 생성 작업 V7:19, 디자인 V8:5, 취향 평가 V12, 취향 리포트 V15)는
            // ON DELETE CASCADE라 users 삭제 때 DB가 함께 지운다.
            fittings.deleteAll(userId, designImages.keys(userId));
            users.delete(userId);
        });
        // 파일은 커밋한 뒤에 지운다. 여기서 못 지운 파일은 대기열에 남아 다시 시도한다.
        try {
            fileCleanup.runBatch();
        } catch (RuntimeException e) {
            log.warn("탈퇴한 회원의 파일 정리를 나중에 다시 시도합니다 userId={}", userId, e);
        }
    }
}
