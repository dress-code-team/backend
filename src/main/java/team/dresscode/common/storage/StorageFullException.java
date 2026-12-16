package team.dresscode.common.storage;

import java.io.IOException;
import java.util.Locale;
import java.util.stream.Stream;

/** 파일을 쓰다가 저장 공간이 모자라 실패했다. 호출한 쪽이 사진은 503, 이미지 생성은 작업 실패로 바꾼다. */
public class StorageFullException extends RuntimeException {
    /** 운영체제가 알려주는 "공간 부족" 사유. Linux·macOS(ENOSPC), 사용량 제한(EDQUOT), Windows. */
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
