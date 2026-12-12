package team.dresscode.common.response;

import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class ApiExceptionHandler {
    private static final String BAD_REQUEST_MESSAGE = "잘못된 요청입니다.";

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ApiResponse<Void>> handle(ApiException exception) {
        return ResponseEntity.status(exception.status())
                .body(ApiResponse.error(exception.code(), exception.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiResponse<Void>> handle(MethodArgumentNotValidException exception) {
        var fieldError = exception.getBindingResult().getFieldError();
        var message = fieldError == null || fieldError.getDefaultMessage() == null
                ? BAD_REQUEST_MESSAGE
                : fieldError.getDefaultMessage();
        return ResponseEntity.badRequest().body(ApiResponse.error("COMMON400", message));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ApiResponse<Void>> handle(HttpMessageNotReadableException exception) {
        return ResponseEntity.badRequest().body(ApiResponse.error("COMMON400", BAD_REQUEST_MESSAGE));
    }
}
