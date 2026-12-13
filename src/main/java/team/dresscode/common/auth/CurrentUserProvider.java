package team.dresscode.common.auth;

/** 요청을 보낸 사용자의 ID를 알려준다. */
public interface CurrentUserProvider {
    Long currentUserId();
}
