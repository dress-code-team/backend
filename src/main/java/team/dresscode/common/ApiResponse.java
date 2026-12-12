package team.dresscode.common;

/** 모든 API가 함께 쓰는 응답 형식. */
public record ApiResponse<T>(boolean success, String code, String message, T data) {
    public static <T> ApiResponse<T> ok(String message, T data) {
        return new ApiResponse<>(true, "COMMON200", message, data);
    }

    public static <T> ApiResponse<T> created(String message, T data) {
        return new ApiResponse<>(true, "COMMON201", message, data);
    }

    public static ApiResponse<Void> fail(ErrorCode error) {
        return new ApiResponse<>(false, error.name(), error.message(), null);
    }
}
