package team.dresscode.domain.auth.service;

/** 검증에 성공하면 구글 계정 정보를 돌려주고, 실패하면 InvalidTokenException을 던진다. */
public interface GoogleTokenVerifier {
    GoogleUser verify(String idToken);
}
