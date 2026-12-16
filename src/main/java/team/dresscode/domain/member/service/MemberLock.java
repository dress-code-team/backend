package team.dresscode.domain.member.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import team.dresscode.domain.member.repository.UserRepository;

/**
 * 파일을 남기는 쓰기가 탈퇴와 겹치지 않게 한다. 트랜잭션의 첫 조회로 불러야 한다.
 * MySQL 버전에 따라 외래 키 검사는 회원 행을 잠그지 않아 직접 잠근다.
 */
@Service
public class MemberLock {
    private final UserRepository users;

    MemberLock(UserRepository users) {
        this.users = users;
    }

    /** 트랜잭션이 끝날 때까지 탈퇴를 막는다. 이미 탈퇴했으면 false다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean hold(long userId) {
        return users.lockShared(userId);
    }
}
