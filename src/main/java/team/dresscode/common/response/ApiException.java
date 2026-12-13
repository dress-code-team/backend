package team.dresscode.common.response;

import org.springframework.http.HttpStatus;

/** 에러 코드와 함께 응답해야 하는 업무 예외. */
public class ApiException extends RuntimeException {
    private final HttpStatus status;
    private final String code;

    public ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public ApiException(ErrorCode error) {
        this(error.status(), error.name(), error.message());
    }

    public static ApiException badRequest(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "COMMON400", message);
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }
}
