package team.dresscode.common.response;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
    COMMON400(HttpStatus.BAD_REQUEST, "잘못된 요청입니다."),
    AUTH4001(HttpStatus.BAD_REQUEST, "구글 인증 코드가 잘못됐거나 만료됐습니다."),
    AUTH401(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다."),
    AUTH4011(HttpStatus.UNAUTHORIZED, "액세스 토큰이 만료됐습니다."),
    AUTH4012(HttpStatus.UNAUTHORIZED, "유효하지 않은 토큰입니다."),
    MEDIA4001(HttpStatus.BAD_REQUEST, "JPG, PNG, WEBP 사진만 올릴 수 있습니다."),
    MEDIA4002(HttpStatus.BAD_REQUEST, "사진은 10MB 이하만 올릴 수 있습니다."),
    MEDIA5031(HttpStatus.SERVICE_UNAVAILABLE, "서버의 저장 공간이 부족해 지금은 사진을 올릴 수 없습니다. 잠시 후 다시 시도해 주세요."),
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
