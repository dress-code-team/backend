package team.dresscode.common;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
    COMMON400(HttpStatus.BAD_REQUEST, "잘못된 요청입니다."),
    AUTH4001(HttpStatus.BAD_REQUEST, "구글 인증 코드가 잘못됐거나 만료됐습니다."),
    AUTH401(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다."),
    AUTH4011(HttpStatus.UNAUTHORIZED, "액세스 토큰이 만료됐습니다."),
    AUTH4012(HttpStatus.UNAUTHORIZED, "유효하지 않은 토큰입니다."),
    COMMON403(HttpStatus.FORBIDDEN, "권한이 없습니다."),
    COMMON404(HttpStatus.NOT_FOUND, "대상을 찾을 수 없습니다."),
    COMMON409(HttpStatus.CONFLICT, "이미 있는 데이터와 충돌합니다."),
    COMMON500(HttpStatus.INTERNAL_SERVER_ERROR, "서버 오류가 발생했습니다.");

    private final HttpStatus status;
    private final String message;

    ErrorCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }

    public HttpStatus status() {
        return status;
    }

    public String message() {
        return message;
    }
}
