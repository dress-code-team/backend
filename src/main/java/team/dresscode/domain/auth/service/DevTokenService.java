package team.dresscode.domain.auth.service;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import team.dresscode.domain.member.repository.UserRepository;

/** 로컬 개발용. 구글 로그인 없이 테스트 회원의 액세스 토큰을 발급한다. */
@Service
@Profile("local")
public class DevTokenService {
    public record DevToken(long userId, String accessToken) {}

    private final UserRepository users;
    private final AccessTokenService accessTokens;

    DevTokenService(UserRepository users, AccessTokenService accessTokens) {
        this.users = users;
        this.accessTokens = accessTokens;
    }

    @Transactional
    public DevToken issue() {
        long userId = users.findOrCreate("dev-test-user", "테스트").id();
        return new DevToken(userId, accessTokens.issue(userId, null));
    }
}
