package team.dresscode.domain.media.service;

import java.util.Arrays;
import java.util.Optional;

/** 받는 사진 형식. 파일 이름이나 Content-Type은 믿지 않고 내용 앞부분으로 구분한다. */
enum PhotoType {
    JPEG("image/jpeg", "jpg"), PNG("image/png", "png"), WEBP("image/webp", "webp");

    private static final byte[] JPEG_HEAD = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] PNG_HEAD = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    private static final byte[] RIFF = {'R', 'I', 'F', 'F'};
    private static final byte[] WEBP_MARK = {'W', 'E', 'B', 'P'};

    final String mimeType;
    final String extension;

    PhotoType(String mimeType, String extension) {
        this.mimeType = mimeType;
        this.extension = extension;
    }

    static Optional<PhotoType> of(byte[] content) {
        if (matches(content, 0, JPEG_HEAD)) {
            return Optional.of(JPEG);
        }
        if (matches(content, 0, PNG_HEAD)) {
            return Optional.of(PNG);
        }
        // WEBP는 RIFF 상자라서 4바이트 길이 뒤의 표시까지 확인한다.
        if (matches(content, 0, RIFF) && matches(content, 8, WEBP_MARK)) {
            return Optional.of(WEBP);
        }
        return Optional.empty();
    }

    private static boolean matches(byte[] content, int from, byte[] expected) {
        return content.length >= from + expected.length
                && Arrays.equals(content, from, from + expected.length, expected, 0, expected.length);
    }
}
