package team.dresscode.common;

public class ApiException extends RuntimeException {
    private final ErrorCode error;

    public ApiException(ErrorCode error) {
        super(error.message());
        this.error = error;
    }

    public ErrorCode error() {
        return error;
    }
}
