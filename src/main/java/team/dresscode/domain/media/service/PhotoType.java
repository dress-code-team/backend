package team.dresscode.domain.media.service;

import java.util.Arrays;
import java.util.Optional;

/**
 * 받는 사진 형식. 파일 이름이나 Content-Type은 믿지 않고 내용으로 구분한다.
 *
 * <p>앞부분이 맞아도 중간에 끊긴 파일은 받지 않는다. 확인은 파일의 구조(JPEG 마커, PNG 청크, WEBP의 RIFF 크기)만
 * 따라가며, 이미지를 디코딩하지 않는다. 확실히 잘린 경우만 거절하고, 모르는 마커나 예외적인 구조는 거절 근거로
 * 쓰지 않는다. 끝 표시 뒤에 덧붙은 바이트(일부 단말의 트레일러 등)는 보지 않는다.
 * 규칙의 출처: JPEG은 ITU-T T.81(ISO/IEC 10918-1) B.1.1.2~B.1.1.5(마커, 마커 세그먼트, 엔트로피 코딩 데이터)와
 * B.2.1(고수준 구문, EOI), PNG는 W3C PNG 2판(2003) 5.3 Chunk layout과 11.2.5 IEND Image trailer,
 * WEBP는 WebP Container Specification의 RIFF 헤더 File Size(오프셋 8부터의 파일 크기).
 */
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
        var type = byHead(content);
        if (type == null || type.endsEarly(content)) {
            return Optional.empty();
        }
        return Optional.of(type);
    }

    private static PhotoType byHead(byte[] content) {
        if (matches(content, 0, JPEG_HEAD)) {
            return JPEG;
        }
        if (matches(content, 0, PNG_HEAD)) {
            return PNG;
        }
        // WEBP는 RIFF 상자라서 4바이트 길이 뒤의 표시까지 확인한다.
        if (matches(content, 0, RIFF) && matches(content, 8, WEBP_MARK)) {
            return WEBP;
        }
        return null;
    }

    /** 끝 표시에 닿기 전에 파일이 끝났다고 확실할 때만 true. 알 수 없는 구조는 false(받는다). */
    private boolean endsEarly(byte[] c) {
        return switch (this) {
            case JPEG -> jpegEndsEarly(c);
            case PNG -> pngEndsEarly(c);
            case WEBP -> webpEndsEarly(c);
        };
    }

    /** SOI 다음부터 마커를 따라가 EOI(FF D9)에 닿는지 본다. 압축 데이터는 읽지 않고 마커 위치만 찾는다. */
    private static boolean jpegEndsEarly(byte[] c) {
        int n = c.length;
        int pos = 2;
        while (true) {
            if (pos >= n) {
                return true;
            }
            if (c[pos] != (byte) 0xFF) {
                return false;
            }
            while (pos < n && c[pos] == (byte) 0xFF) {
                pos++; // 마커 앞의 채움 바이트
            }
            if (pos >= n) {
                return true;
            }
            int marker = c[pos++] & 0xFF;
            if (marker == 0xD9) {
                return false;
            }
            if (marker == 0x00 || marker == 0xD8) {
                return false;
            }
            if (marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7)) {
                continue; // 길이가 없는 마커(TEM, RSTn)
            }
            if (marker < 0xC0) {
                return false; // 예약된 마커. 무엇인지 모르므로 판단하지 않는다.
            }
            if (pos + 2 > n) {
                return true;
            }
            int length = ((c[pos] & 0xFF) << 8) | (c[pos + 1] & 0xFF);
            if (length < 2) {
                return false;
            }
            if (pos + length > n) {
                return true;
            }
            pos += length;
            if (marker == 0xDA) { // SOS. 뒤따르는 압축 데이터를 건너뛰고 다음 마커로 간다.
                pos = nextMarkerAfterScan(c, pos);
                if (pos < 0) {
                    return true;
                }
            }
        }
    }

    /** 압축 데이터 안의 FF 00(채움 바이트), RSTn, 연속 FF를 건너뛰고 다음 마커의 FF 위치를 돌려준다. 없거나 FF D8(압축 데이터 안에는 나올 수 없음)이면 -1. */
    private static int nextMarkerAfterScan(byte[] c, int from) {
        int n = c.length;
        for (int i = from; i < n; i++) {
            if (c[i] != (byte) 0xFF) {
                continue;
            }
            if (i + 1 >= n) {
                return -1;
            }
            int next = c[i + 1] & 0xFF;
            if (next == 0x00 || (next >= 0xD0 && next <= 0xD7)) {
                i++;
            } else if (next != 0xFF) {
                return next == 0xD8 ? -1 : i; // 압축 데이터의 FF는 FF 00으로만 나온다(B.1.1.5). SOI는 손상된 것으로 본다.
            }
        }
        return -1;
    }

    /** 시그니처 뒤의 청크(길이 4, 종류 4, 데이터, CRC 4)를 따라가 IEND에 닿는지 본다. CRC 값은 확인하지 않고, IEND 뒤의 바이트는 보지 않는다. */
    private static boolean pngEndsEarly(byte[] c) {
        int n = c.length;
        int pos = 8;
        while (true) {
            if (pos >= n || pos + 8L > n) {
                return true;
            }
            long length = ((c[pos] & 0xFFL) << 24) | ((c[pos + 1] & 0xFFL) << 16) | ((c[pos + 2] & 0xFFL) << 8)
                    | (c[pos + 3] & 0xFFL);
            if (length > Integer.MAX_VALUE) {
                return true; // 명세(5.3)가 허용하지 않는 길이(2^31 이상)이므로 잘린 것으로 본다.
            }
            long end = pos + 8L + length + 4;
            if (end > n) {
                return true;
            }
            if (pos == 8 && !(c[pos + 4] == 'I' && c[pos + 5] == 'H' && c[pos + 6] == 'D' && c[pos + 7] == 'R')) {
                return true; // 명세(11.2.2)상 첫 청크는 IHDR다. 아니면 손상된 것으로 본다.
            }
            if (c[pos + 4] == 'I' && c[pos + 5] == 'E' && c[pos + 6] == 'N' && c[pos + 7] == 'D') {
                return length != 0; // 명세상 IEND의 데이터 길이는 0이다. 아니면 손상된 것으로 본다.
            }
            pos = (int) end;
        }
    }

    /** RIFF 헤더의 파일 크기(리틀엔디언, 앞 8바이트 제외)가 실제 길이보다 크면 잘린 것이다. 더 짧게 적힌 것은 받는다. */
    private static boolean webpEndsEarly(byte[] c) {
        long size = (c[4] & 0xFFL) | ((c[5] & 0xFFL) << 8) | ((c[6] & 0xFFL) << 16) | ((c[7] & 0xFFL) << 24);
        return size + 8 > c.length;
    }

    private static boolean matches(byte[] content, int from, byte[] expected) {
        return content.length >= from + expected.length
                && Arrays.equals(content, from, from + expected.length, expected, 0, expected.length);
    }
}
