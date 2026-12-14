package team.dresscode.common.response;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * 모든 에러를 공통 응답 형식으로 바꾼다.
 * 인증(401)과 권한(403) 에러는 여기서 다루지 않고 보안 설정에 맡긴다.
 */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ApiResponse<Void>> handleApiException(ApiException exception) {
        return ResponseEntity.status(exception.status())
                .body(ApiResponse.error(exception.code(), exception.getMessage()));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiResponse<Void>> handleUnexpected(Exception exception) throws Exception {
        if (exception instanceof AccessDeniedException || exception instanceof AuthenticationException) {
            throw exception;
        }
        log.error("처리하지 못한 예외", exception);
        return ResponseEntity.internalServerError().body(error(HttpStatus.INTERNAL_SERVER_ERROR));
    }

    /** 읽을 수 없는 multipart 본문. */
    @ExceptionHandler(MultipartException.class)
    ResponseEntity<ApiResponse<Void>> handleBrokenUpload(MultipartException exception) {
        return ResponseEntity.badRequest().body(error(HttpStatus.BAD_REQUEST));
    }

    /** 업로드 한도는 서버 설정(spring.servlet.multipart)이 먼저 막는다. 지금 업로드는 사진뿐이다. */
    @Override
    protected ResponseEntity<Object> handleMaxUploadSizeExceededException(
            MaxUploadSizeExceededException exception, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        var error = ErrorCode.MEDIA4002;
        return ResponseEntity.status(error.status()).body(ApiResponse.error(error.name(), error.message()));
    }

    /** 요청 값 검증 실패는 어떤 값이 잘못됐는지 메시지로 알려준다. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException exception, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        var fieldError = exception.getBindingResult().getFieldError();
        var body = fieldError == null || fieldError.getDefaultMessage() == null
                ? error(status)
                : ApiResponse.error("COMMON400", fieldError.getDefaultMessage());
        return ResponseEntity.status(status).headers(headers).body(body);
    }

    /** Spring MVC가 직접 내는 에러(없는 주소, 지원하지 않는 메서드와 형식, 읽을 수 없는 본문 등). */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception exception, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        if (status.is5xxServerError()) {
            log.error("요청 처리 중 서버 오류", exception);
        }
        return ResponseEntity.status(status).headers(headers).body(error(status));
    }

    private static ApiResponse<Void> error(HttpStatusCode status) {
        var message = switch (status.value()) {
            case 400 -> "잘못된 요청입니다.";
            case 404 -> "대상을 찾을 수 없습니다.";
            case 405 -> "지원하지 않는 메서드입니다.";
            case 415 -> "지원하지 않는 요청 형식입니다.";
            case 500 -> "서버 오류가 발생했습니다.";
            default -> "요청을 처리할 수 없습니다.";
        };
        return ApiResponse.error("COMMON" + status.value(), message);
    }
}
