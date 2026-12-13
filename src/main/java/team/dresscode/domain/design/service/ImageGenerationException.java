package team.dresscode.domain.design.service;

/** 이미지 생성 실패. errorCode는 작업의 errorCode로 저장돼 화면에 전달된다. */
public class ImageGenerationException extends RuntimeException {
    /** 생성 서비스 오류나 시간 초과. 다시 시도할 수 있다. */
    public static final String GENERATION_FAILED = "GENERATION_FAILED";
    /** 내용 정책으로 거절됨. 입력을 바꿔야 한다. */
    public static final String CONTENT_REJECTED = "CONTENT_REJECTED";
    /** 서버에 API 키가 설정되지 않음. */
    public static final String NOT_CONFIGURED = "NOT_CONFIGURED";
    /** 서버가 다시 시작돼 작업이 중단됨. */
    public static final String INTERRUPTED = "INTERRUPTED";

    private final String errorCode;

    public ImageGenerationException(String errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
    }

    public String errorCode() {
        return errorCode;
    }
}
