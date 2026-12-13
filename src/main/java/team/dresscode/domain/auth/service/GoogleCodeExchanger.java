package team.dresscode.domain.auth.service;

/** 인증 코드를 구글 ID 토큰으로 바꾼다. 코드나 돌아올 주소가 잘못되면 InvalidTokenException을 던진다. */
public interface GoogleCodeExchanger {
    String exchange(String code, String redirectUri);
}
