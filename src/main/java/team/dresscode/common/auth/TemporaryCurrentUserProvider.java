package team.dresscode.common.auth;

import org.springframework.stereotype.Component;

/**
 * 임시 구현. 로그인(JWT)이 들어오기 전까지 고정된 사용자 ID를 돌려준다.
 * 로그인이 추가되면 토큰에서 사용자 ID를 읽는 구현으로 바꾼다.
 */
@Component
class TemporaryCurrentUserProvider implements CurrentUserProvider {
    private static final Long TEMPORARY_USER_ID = 1L;

    @Override
    public Long currentUserId() {
        return TEMPORARY_USER_ID;
    }
}
