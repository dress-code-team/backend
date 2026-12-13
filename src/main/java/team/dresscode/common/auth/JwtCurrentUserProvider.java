package team.dresscode.common.auth;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** 액세스 토큰의 subject가 사용자 ID다. 인증이 필요한 요청에서만 호출한다. */
@Component
class JwtCurrentUserProvider implements CurrentUserProvider {
    @Override
    public Long currentUserId() {
        return Long.valueOf(SecurityContextHolder.getContext().getAuthentication().getName());
    }
}
