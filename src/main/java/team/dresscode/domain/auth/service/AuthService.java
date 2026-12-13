package team.dresscode.domain.auth.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import team.dresscode.domain.auth.repository.AuthSessionRepository;
import team.dresscode.domain.member.repository.UserRepository;

@Service
public class AuthService {
    public record Tokens(String accessToken, String refreshToken) {}

    public record Login(Tokens tokens, UserRepository.User user) {}

    private static final String DEFAULT_NICKNAME = "예비신부";

    private final GoogleCodeExchanger codes;
    private final GoogleTokenVerifier google;
    private final TransactionTemplate transaction;
    private final AccessTokenService accessTokens;
    private final UserRepository users;
    private final AuthSessionRepository sessions;
    private final Duration refreshTtl;
    private final SecureRandom random = new SecureRandom();

    AuthService(GoogleCodeExchanger codes, GoogleTokenVerifier google, TransactionTemplate transaction, AccessTokenService accessTokens, UserRepository users,
            AuthSessionRepository sessions, @Value("${auth.refresh-token-ttl}") Duration refreshTtl) {
        this.codes = codes;
        this.google = google;
        this.transaction = transaction;
        this.accessTokens = accessTokens;
        this.users = users;
        this.sessions = sessions;
        this.refreshTtl = refreshTtl;
    }

    /** 구글 호출 동안 DB 연결을 잡지 않도록 트랜잭션은 그 뒤에 시작한다. */
    public Login loginWithGoogle(String code, String redirectUri) {
        var account = google.verify(codes.exchange(code, redirectUri));
        return transaction.execute(status -> {
            var user = users.findOrCreate(account.subject(), nickname(account.name()));
            return new Login(issue(user.id()), user);
        });
    }

    /** 닉네임 규칙(1~20자)에 맞춘다. */
    private static String nickname(String name) {
        if (name == null || name.isBlank()) {
            return DEFAULT_NICKNAME;
        }
        var trimmed = name.strip();
        return trimmed.codePointCount(0, trimmed.length()) <= 20
                ? trimmed : trimmed.substring(0, trimmed.offsetByCodePoints(0, 20));
    }

    /** 리프레시 토큰은 한 번만 쓸 수 있다. 같은 세션의 토큰을 새 값으로 바꾼다. */
    @Transactional
    public Tokens refresh(String refreshToken) {
        var session = sessions.findForUpdate(hash(refreshToken), Instant.now())
                .orElseThrow(InvalidTokenException::new);
        var next = newRefreshToken();
        sessions.rotate(session.sessionId(), hash(next), Instant.now().plus(refreshTtl));
        return new Tokens(accessTokens.issue(session.userId(), session.sessionId()), next);
    }

    /** 현재 기기의 세션만 끝낸다. */
    @Transactional
    public void logout(long userId, Long sessionId) {
        if (sessionId != null) {
            sessions.delete(sessionId, userId);
        }
    }

    private Tokens issue(long userId) {
        var refreshToken = newRefreshToken();
        long sessionId = sessions.create(userId, hash(refreshToken), Instant.now().plus(refreshTtl));
        return new Tokens(accessTokens.issue(userId, sessionId), refreshToken);
    }

    private String newRefreshToken() {
        var bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String hash(String token) {
        try {
            var digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
