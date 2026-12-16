package team.dresscode.domain.media.service;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static team.dresscode.domain.media.PhotoFixtures.JPEG;
import static team.dresscode.domain.media.PhotoFixtures.JPEG_PROGRESSIVE;
import static team.dresscode.domain.media.PhotoFixtures.JPEG_RESTART;
import static team.dresscode.domain.media.PhotoFixtures.PNG;
import static team.dresscode.domain.media.PhotoFixtures.WEBP;
import static team.dresscode.domain.media.PhotoFixtures.WEBP_LOSSLESS;

/** 형식은 앞부분으로, 잘렸는지는 구조(마커·청크·RIFF 크기)로만 본다. 의심스러우면 받고, 확실히 잘린 것만 거절한다. */
class PhotoTypeTest {
    private static final Map<String, byte[]> JPEGS = Map.of("baseline", JPEG, "progressive", JPEG_PROGRESSIVE,
            "restart", JPEG_RESTART);

    private static byte[] bytes(int... values) {
        var result = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            result[i] = (byte) values[i];
        }
        return result;
    }

    private static byte[] concat(byte[]... parts) {
        var out = new java.io.ByteArrayOutputStream();
        for (var part : parts) {
            out.writeBytes(part);
        }
        return out.toByteArray();
    }

    private static PhotoType typeOf(byte[] content) {
        return PhotoType.of(content).orElse(null);
    }

    @Test
    void acceptsCompleteFilesOfEachType() {
        JPEGS.forEach((name, content) -> assertThat(typeOf(content)).as(name).isEqualTo(PhotoType.JPEG));
        assertThat(typeOf(PNG)).isEqualTo(PhotoType.PNG);
        assertThat(typeOf(WEBP)).isEqualTo(PhotoType.WEBP);
        assertThat(typeOf(WEBP_LOSSLESS)).isEqualTo(PhotoType.WEBP);
    }

    @Test
    void theFixturesReallyAreWhatTheyAreMeantToBe() {
        // 픽스처가 바뀌어 검증이 의미 없어지는 것을 막는다. 진행형은 SOS가 여러 번, 리스타트 파일은 RSTn이 있어야 한다.
        assertThat(count(JPEG_PROGRESSIVE, 0xDA)).isGreaterThan(1);
        assertThat(count(JPEG_RESTART, 0xD0, 0xD1, 0xD2, 0xD3, 0xD4, 0xD5, 0xD6, 0xD7)).isGreaterThan(0);
        assertThat(count(JPEG, 0xE1)).as("EXIF 세그먼트").isGreaterThan(0);
    }

    private static int count(byte[] content, int... markers) {
        int found = 0;
        for (int i = 0; i + 1 < content.length; i++) {
            if (content[i] == (byte) 0xFF) {
                for (int marker : markers) {
                    if (content[i + 1] == (byte) marker) {
                        found++;
                    }
                }
            }
        }
        return found;
    }

    @Test
    void rejectsEveryProperPrefixOfACompleteFile() {
        // 끝 표시에 닿기 전에 끝난 파일은 어디서 잘렸든 거절한다. 구조가 모두 알려진 파일이라 예외가 없어야 한다.
        for (var entry : JPEGS.entrySet()) {
            assertAllPrefixesRejected(entry.getKey(), entry.getValue());
        }
        assertAllPrefixesRejected("png", PNG);
        assertAllPrefixesRejected("webp lossy", WEBP);
        assertAllPrefixesRejected("webp lossless", WEBP_LOSSLESS);
    }

    private static void assertAllPrefixesRejected(String name, byte[] full) {
        for (int length = 0; length < full.length; length++) {
            assertThat(PhotoType.of(Arrays.copyOf(full, length))).as("%s %d/%d바이트", name, length, full.length)
                    .isEmpty();
        }
    }

    @Test
    void ignoresWhatFollowsTheEndMarker() {
        var padding = new byte[4096];
        var trailer = "\0\0\0\u0018ftypmp42 모션 포토처럼 끝에 덧붙은 데이터".getBytes(StandardCharsets.UTF_8);
        assertThat(typeOf(concat(JPEG, padding))).isEqualTo(PhotoType.JPEG);
        assertThat(typeOf(concat(JPEG, trailer))).isEqualTo(PhotoType.JPEG);
        assertThat(typeOf(concat(JPEG_PROGRESSIVE, trailer))).isEqualTo(PhotoType.JPEG);
        assertThat(typeOf(concat(PNG, trailer))).isEqualTo(PhotoType.PNG);
        assertThat(typeOf(concat(WEBP, trailer))).isEqualTo(PhotoType.WEBP);
    }

    @Test
    void anEmbeddedThumbnailDoesNotCountAsTheEndOfThePhoto() {
        // EXIF 안의 썸네일에도 FF D8 ... FF D9가 있다. 세그먼트 길이로 건너뛰어야 본문이 잘린 것을 알아본다.
        var thumbnail = bytes(0xFF, 0xD8, 0xFF, 0xD9);
        var payload = concat("Exif\0\0".getBytes(StandardCharsets.ISO_8859_1), thumbnail);
        int length = payload.length + 2;
        var app1 = concat(bytes(0xFF, 0xE1, length >> 8, length & 0xFF), payload);
        var withThumbnail = concat(Arrays.copyOf(JPEG, 2), app1, Arrays.copyOfRange(JPEG, 2, JPEG.length));

        assertThat(typeOf(withThumbnail)).isEqualTo(PhotoType.JPEG);
        assertThat(PhotoType.of(Arrays.copyOf(withThumbnail, withThumbnail.length / 2))).isEmpty();
        assertThat(PhotoType.of(Arrays.copyOf(withThumbnail, withThumbnail.length - 1))).isEmpty();
    }

    @Test
    void rejectsJpegThatEndsInsideASegmentOrBeforeTheScanData() {
        assertThat(PhotoType.of(bytes(0xFF, 0xD8, 0xFF, 0xE0, 0x00, 0x10, 'J', 'F'))).isEmpty();
        assertThat(PhotoType.of(bytes(0xFF, 0xD8, 0xFF, 0xE0))).isEmpty();
        assertThat(PhotoType.of(bytes(0xFF, 0xD8, 0xFF))).isEmpty();
        assertThat(PhotoType.of(bytes(0xFF, 0xD8, 0xFF, 0xDA, 0x00, 0x02))).isEmpty();
    }

    @Test
    void rejectsSoiInsideTheScanData() {
        // 압축 데이터 안의 FF는 FF 00으로만 나온다(T.81 B.1.1.5). 그 안에 FF D8이 있으면 정상 데이터가 아니다.
        for (var photo : new byte[][] {JPEG, JPEG_PROGRESSIVE, JPEG_RESTART}) {
            // 마지막 SOS 헤더가 끝나는 자리부터 EOI 앞까지가 압축 데이터다. 그 중간에 넣는다.
            int sos = -1;
            for (int i = 2; i < photo.length - 3; i++) {
                if (photo[i] == (byte) 0xFF && photo[i + 1] == (byte) 0xDA && ((photo[i + 2] & 0xFF) << 8 | (photo[i + 3] & 0xFF)) < 64) {
                    sos = i;
                }
            }
            assertThat(sos).isPositive();
            int dataStart = sos + 2 + ((photo[sos + 2] & 0xFF) << 8 | (photo[sos + 3] & 0xFF));
            int mid = dataStart + Math.max(1, (photo.length - 2 - dataStart) / 2);
            while (photo[mid - 1] == (byte) 0xFF) {
                mid++; // FF 00 짝을 깨지 않는 자리에 넣는다.
            }
            assertThat(mid).isLessThan(photo.length - 2);
            var head = Arrays.copyOf(photo, mid);
            var withSoi = concat(head, bytes(0xFF, 0xD8), Arrays.copyOfRange(photo, mid, photo.length));
            // EOI가 없는 경우
            assertThat(PhotoType.of(Arrays.copyOf(withSoi, withSoi.length - 2))).isEmpty();
            // EOI가 있어도 압축 데이터 안의 SOI에서 이미 정상이 아니다.
            assertThat(PhotoType.of(withSoi)).isEmpty();
            // 같은 자리에 SOI가 없는 원본은 받는다.
            assertThat(typeOf(photo)).isEqualTo(PhotoType.JPEG);
        }
    }

    @Test
    void doesNotRejectOnWhatItDoesNotUnderstand() {
        // 모르는 마커, 마커 자리에 마커가 아닌 바이트, 길이 필드가 이상한 세그먼트는 거절 근거가 아니다.
        assertThat(typeOf(bytes(0xFF, 0xD8, 0xFF, 0x02, 1, 2, 3))).isEqualTo(PhotoType.JPEG);
        // 압축 데이터 밖(마커 자리)의 SOI는 위치를 모르는 구조로 보고 받는다. 거절하는 것은 압축 데이터 안의 SOI뿐이다.
        assertThat(typeOf(bytes(0xFF, 0xD8, 0xFF, 0xE0, 0x00, 0x02, 0xFF, 0xD8))).isEqualTo(PhotoType.JPEG);
        assertThat(typeOf(bytes(0xFF, 0xD8, 0xFF, 0xE0, 0x00, 0x10, 'J', 'F', 'I', 'F', 0, 1, 1, 0, 0, 1, 0, 1, 0, 0,
                0x12, 0x34))).isEqualTo(PhotoType.JPEG);
        assertThat(typeOf(bytes(0xFF, 0xD8, 0xFF, 0xFE, 0x00, 0x01, 0x00))).isEqualTo(PhotoType.JPEG);
    }

    @Test
    void rejectsPngWhoseChunkRunsPastTheEnd() {
        var tooLong = PNG.clone();
        // 첫 청크(IHDR) 길이를 파일보다 크게 고친다. 2^31-1까지는 명세가 허용하는 길이다.
        tooLong[8] = 0x7F;
        tooLong[9] = (byte) 0xFF;
        tooLong[10] = (byte) 0xFF;
        tooLong[11] = (byte) 0xFF;
        assertThat(PhotoType.of(tooLong)).isEmpty();
        // 명세가 허용하지 않는 길이(2^31 이상)도 잘린 것으로 본다.
        var signature = Arrays.copyOf(PNG, 8);
        assertThat(PhotoType.of(concat(signature, bytes(0x80, 0, 0, 0, 'I', 'D', 'A', 'T', 1, 2, 3)))).isEmpty();
        assertThat(PhotoType.of(concat(signature, bytes(0xFF, 0xFF, 0xFF, 0xFF, 'I', 'D', 'A', 'T', 1, 2, 3)))).isEmpty();
        var oversized = PNG.clone();
        oversized[8] = (byte) 0x80;
        oversized[9] = 0;
        oversized[10] = 0;
        oversized[11] = 0;
        assertThat(PhotoType.of(oversized)).isEmpty();
    }

    @Test
    void doesNotRejectPngOnWhatItDoesNotUnderstand() {
        var signature = Arrays.copyOf(PNG, 8);
        var iend = bytes(0, 0, 0, 0, 'I', 'E', 'N', 'D', 0xAE, 0x42, 0x60, 0x82);
        // IHDR 뒤에 오는 모르는 종류의 청크는 받는다.
        var ihdr = Arrays.copyOfRange(PNG, 8, 33);
        var unknown = bytes(0, 0, 0, 2, 'z', 'Z', 'Z', 'z', 7, 7, 1, 2, 3, 4);
        assertThat(typeOf(concat(signature, ihdr, unknown, iend))).isEqualTo(PhotoType.PNG);
    }

    @Test
    void rejectsPngWhoseFirstChunkIsNotIhdr() {
        var signature = Arrays.copyOf(PNG, 8);
        var ihdr = Arrays.copyOfRange(PNG, 8, 33);
        var iend = bytes(0, 0, 0, 0, 'I', 'E', 'N', 'D', 0xAE, 0x42, 0x60, 0x82);
        var unknown = bytes(0, 0, 0, 2, 'z', 'Z', 'Z', 'z', 7, 7, 1, 2, 3, 4);
        // IHDR가 뒤에 있어도 첫 청크가 아니면 거절한다. IEND만 있는 파일도 같다.
        assertThat(PhotoType.of(concat(signature, unknown, ihdr, iend))).isEmpty();
        assertThat(PhotoType.of(concat(signature, iend))).isEmpty();
    }

    @Test
    void rejectsPngWithoutIend() {
        // 마지막 청크 경계에서 깔끔하게 끝났지만 IEND가 없다.
        var withoutIend = Arrays.copyOf(PNG, PNG.length - 12);
        assertThat(PhotoType.of(withoutIend)).isEmpty();
        assertThat(typeOf(PNG)).isEqualTo(PhotoType.PNG);
    }

    @Test
    void rejectsPngWhoseIendHasData() {
        // 데이터와 CRC가 파일 안에 모두 있어도 IEND의 길이가 0이 아니면 거절한다.
        var withoutIend = Arrays.copyOf(PNG, PNG.length - 12);
        var iend = bytes(0, 0, 0, 1, 'I', 'E', 'N', 'D', 7, 1, 2, 3, 4);
        assertThat(PhotoType.of(concat(withoutIend, iend))).isEmpty();
    }

    @Test
    void comparesTheWebpRiffSizeWithTheActualLength() {
        var larger = WEBP.clone();
        larger[4] = (byte) (larger[4] + 1);
        assertThat(PhotoType.of(larger)).as("RIFF 크기가 실제보다 1 큼").isEmpty();
        var smaller = WEBP.clone();
        smaller[4] = (byte) (smaller[4] - 1);
        assertThat(typeOf(smaller)).as("RIFF 크기가 실제보다 작음").isEqualTo(PhotoType.WEBP);
        var huge = WEBP.clone();
        Arrays.fill(huge, 4, 8, (byte) 0xFF);
        assertThat(PhotoType.of(huge)).as("RIFF 크기가 4GB 가까이").isEmpty();
    }

    @Test
    void stillRejectsContentOfOtherTypes() {
        for (var content : new String[] {"GIF89a-not-allowed", "그냥 글", "RIFF\4\0\0\0WAVEfmt ", "RIFF", "<svg/>", ""}) {
            assertThat(PhotoType.of(content.getBytes(StandardCharsets.UTF_8))).as(content).isEmpty();
        }
    }
}
