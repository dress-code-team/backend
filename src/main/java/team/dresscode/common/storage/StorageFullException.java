package team.dresscode.common.storage;

import java.io.IOException;
import java.util.Locale;
import java.util.stream.Stream;

/** 파일을 쓰다가 저장 공간이 모자라 실패했다. 호출한 쪽이 사진은 503, 이미지 생성은 작업 실패로 바꾼다. */
public class StorageFullException extends RuntimeException {
    /**
     * 운영체제가 알려주는 "공간 부족" 사유 문구(소문자 비교). 자바는 오류 번호가 아니라 이 문구만 준다.
     * <ul>
     * <li>"no space left": 디스크가 가득 찼을 때 Linux가 주는 문구(ENOSPC). 크기를 제한한 Docker 볼륨에서
     *     쓰기를 시도해 {@code java.io.IOException: No space left on device}가 나는 것을 직접 확인했다.</li>
     * <li>"disk quota exceeded": 사용자·폴더 사용량 제한(EDQUOT)에 걸렸을 때의 문구. 실제로 재현해 보지 않았고
     *     {@code LocalImageStorageTest}(36~37줄)의 문자열 검증만 있다.</li>
     * <li>"not enough space": Windows가 디스크 가득 참에 주는 문구. 개발 PC용이며 운영은 Linux 컨테이너다.
     *     실제로 확인하지 않았고 같은 테스트(38줄)의 문자열 검증만 있다.</li>
     * </ul>
     * 위 세 가지가 아닌 문구로 오면 공간 부족으로 알아보지 못하고 일반 저장 실패로 처리된다(ApiExceptionHandler 33줄의 Exception 처리, 500).
     */
    private static final String[] REASONS = {"no space left", "disk quota exceeded", "not enough space"};

    public StorageFullException(Throwable cause) {
        super("저장 공간이 부족해 파일을 쓰지 못했습니다.", cause);
    }

    /** 이 입출력 오류가 저장 공간 부족 때문인지 사유 문구로 가려낸다. */
    static boolean causedBy(IOException e) {
        for (Throwable t = e; t != null; t = t.getCause() == t ? null : t.getCause()) {
            var message = t.getMessage();
            if (message != null && Stream.of(REASONS).anyMatch(message.toLowerCase(Locale.ROOT)::contains)) {
                return true;
            }
        }
        return false;
    }
}
