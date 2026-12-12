package team.dresscode.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
class GlobalExceptionHandler extends ResponseEntityExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler
    ResponseEntity<ApiResponse<Void>> handleApi(ApiException e) {
        return ResponseEntity.status(e.error().status()).body(ApiResponse.fail(e.error()));
    }

    @ExceptionHandler
    ResponseEntity<ApiResponse<Void>> handleUnexpected(Exception e) {
        log.error("unhandled error", e);
        return ResponseEntity.internalServerError().body(ApiResponse.fail(ErrorCode.COMMON500));
    }

    /** 검증 실패, 잘못된 JSON, 없는 경로 같은 Spring MVC 오류. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception e, Object body, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        var error = status.value() == 404 ? ErrorCode.COMMON404
                : status.is4xxClientError() ? ErrorCode.COMMON400 : ErrorCode.COMMON500;
        return new ResponseEntity<>(ApiResponse.fail(error), headers, status);
    }
}
