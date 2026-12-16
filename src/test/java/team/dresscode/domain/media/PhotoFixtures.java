package team.dresscode.domain.media;

import java.util.Base64;

/**
 * 테스트용 작은 정상 사진. 코드로 만든 단색 그라데이션(16x16, 64x64)을 sips와 cwebp, jpegtran으로 변환한 것이며
 * 실제 사람이 찍은 사진이 아니다. 바이너리 파일 대신 Base64로 둔다.
 */
public final class PhotoFixtures {
    private PhotoFixtures() {}

    /** sips가 만든 16x16 기본(baseline) JPEG. EXIF·DRI 마커를 포함한다. */
    public static final byte[] JPEG = Base64.getDecoder().decode(
            "/9j/4AAQSkZJRgABAQAASABIAAD/4QBMRXhpZgAATU0AKgAAAAgAAYdpAAQAAAABAAAAGgAAAAAAA6ABAAMAAAAB" +
            "AAEAAKACAAQAAAABAAAAEKADAAQAAAABAAAAEAAAAAD/7QA4UGhvdG9zaG9wIDMuMAA4QklNBAQAAAAAAAA4QklN" +
            "BCUAAAAAABDUHYzZjwCyBOmACZjs+EJ+/8AAEQgAEAAQAwEiAAIRAQMRAf/EAB8AAAEFAQEBAQEBAAAAAAAAAAAB" +
            "AgMEBQYHCAkKC//EALUQAAIBAwMCBAMFBQQEAAABfQECAwAEEQUSITFBBhNRYQcicRQygZGhCCNCscEVUtHwJDNi" +
            "coIJChYXGBkaJSYnKCkqNDU2Nzg5OkNERUZHSElKU1RVVldYWVpjZGVmZ2hpanN0dXZ3eHl6g4SFhoeIiYqSk5SV" +
            "lpeYmZqio6Slpqeoqaqys7S1tre4ubrCw8TFxsfIycrS09TV1tfY2drh4uPk5ebn6Onq8fLz9PX29/j5+v/EAB8B" +
            "AAMBAQEBAQEBAQEAAAAAAAABAgMEBQYHCAkKC//EALURAAIBAgQEAwQHBQQEAAECdwABAgMRBAUhMQYSQVEHYXET" +
            "IjKBCBRCkaGxwQkjM1LwFWJy0QoWJDThJfEXGBkaJicoKSo1Njc4OTpDREVGR0hJSlNUVVZXWFlaY2RlZmdoaWpz" +
            "dHV2d3h5eoKDhIWGh4iJipKTlJWWl5iZmqKjpKWmp6ipqrKztLW2t7i5usLDxMXGx8jJytLT1NXW19jZ2uLj5OXm" +
            "5+jp6vLz9PX29/j5+v/bAEMAAgICAgICBAICBAYEBAQGCAYGBgYICggICAgICgwKCgoKCgoMDAwMDAwMDA4ODg4O" +
            "DhAQEBAQEhISEhISEhISEv/bAEMBAwMDBQQFCAQECBMNCw0TExMTExMTExMTExMTExMTExMTExMTExMTExMTExMT" +
            "ExMTExMTExMTExMTExMTExMTE//dAAQAAf/aAAwDAQACEQMRAD8A+APCnwq+7+7/AEr6Z8J/Cn7v7v8ASvpPwn8K" +
            "vu/u/wBK+mvCnwp+7+7/AErr4h8QN/fF4PeKP8P3z//Z");

    /** 위 JPEG을 jpegtran -progressive로 바꾼 진행형 JPEG. SOS가 10번 나온다. */
    public static final byte[] JPEG_PROGRESSIVE = Base64.getDecoder().decode(
            "/9j/4AAQSkZJRgABAQAASABIAAD/2wBDAAICAgICAgQCAgQGBAQEBggGBgYGCAoICAgICAoMCgoKCgoKDAwMDAwM" +
            "DAwODg4ODg4QEBAQEBISEhISEhISEhL/2wBDAQMDAwUEBQgEBAgTDQsNExMTExMTExMTExMTExMTExMTExMTExMT" +
            "ExMTExMTExMTExMTExMTExMTExMTExMTExP/wgARCAAQABADASIAAhEBAxEB/8QAFQABAQAAAAAAAAAAAAAAAAAA" +
            "Bwj/xAAVAQEBAAAAAAAAAAAAAAAAAAABA//aAAwDAQACEAMQAAABn9NSU2p//8QAFhAAAwAAAAAAAAAAAAAAAAAA" +
            "AAQF/9oACAEBAAEFAlZQpKFJQrKP/8QAFxEBAAMAAAAAAAAAAAAAAAAABgAhMv/aAAgBAwEBPwEeozc//8QAFxEA" +
            "AwEAAAAAAAAAAAAAAAAAAAUGYf/aAAgBAgEBPwFhQaf/xAAVEAEBAAAAAAAAAAAAAAAAAAAAMf/aAAgBAQAGPwKI" +
            "iP/EABUQAQEAAAAAAAAAAAAAAAAAAAAx/9oACAEBAAE/IZESBM//2gAMAwEAAgADAAAAEL//xAAUEQEAAAAAAAAA" +
            "AAAAAAAAAAAA/9oACAEDAQE/EG//xAAVEQEBAAAAAAAAAAAAAAAAAAAAMf/aAAgBAgEBPxCz/8QAFRABAQAAAAAA" +
            "AAAAAAAAAAAAAPH/2gAIAQEAAT8QmICIkP/Z");

    /** 64x64 JPEG에 jpegtran -restart 1을 적용해 RSTn 마커 3개가 들어 있다. */
    public static final byte[] JPEG_RESTART = Base64.getDecoder().decode(
            "/9j/4AAQSkZJRgABAQAASABIAAD/2wBDAAQEBAQEBAYEBAYJBgYGCQwJCQkJDA8MDAwMDA8SDw8PDw8PEhISEhIS" +
            "EhIVFRUVFRUZGRkZGRwcHBwcHBwcHBz/2wBDAQQFBQcHBwwHBwwdFBAUHR0dHR0dHR0dHR0dHR0dHR0dHR0dHR0d" +
            "HR0dHR0dHR0dHR0dHR0dHR0dHR0dHR0dHR3/wAARCABAAEADASIAAhEBAxEB/8QAHwAAAQUBAQEBAQEAAAAAAAAA" +
            "AAECAwQFBgcICQoL/8QAtRAAAgEDAwIEAwUFBAQAAAF9AQIDAAQRBRIhMUEGE1FhByJxFDKBkaEII0KxwRVS0fAk" +
            "M2JyggkKFhcYGRolJicoKSo0NTY3ODk6Q0RFRkdISUpTVFVWV1hZWmNkZWZnaGlqc3R1dnd4eXqDhIWGh4iJipKT" +
            "lJWWl5iZmqKjpKWmp6ipqrKztLW2t7i5usLDxMXGx8jJytLT1NXW19jZ2uHi4+Tl5ufo6erx8vP09fb3+Pn6/8QA" +
            "HwEAAwEBAQEBAQEBAQAAAAAAAAECAwQFBgcICQoL/8QAtREAAgECBAQDBAcFBAQAAQJ3AAECAxEEBSExBhJBUQdh" +
            "cRMiMoEIFEKRobHBCSMzUvAVYnLRChYkNOEl8RcYGRomJygpKjU2Nzg5OkNERUZHSElKU1RVVldYWVpjZGVmZ2hp" +
            "anN0dXZ3eHl6goOEhYaHiImKkpOUlZaXmJmaoqOkpaanqKmqsrO0tba3uLm6wsPExcbHyMnK0tPU1dbX2Nna4uPk" +
            "5ebn6Onq8vP09fb3+Pn6/90ABAAE/9oADAMBAAIRAxEAPwD4bgs844rZg07PatOzss44rqLTTs44r2spy365bQzw" +
            "uY8vU56DSs9q2YNGz/DXQeXFbEJt3v6Dt9TVuG3u58c7B6Lx+vX9a+hr5fleHqewlF1Ki3UVt6t6L0V2uqPt8BmE" +
            "2k72Rlx6NGgDSYUdMnitCPTbNSAzg/QE/wAs1rxaXBBjziFJ7dT+QrUgt1PEMBPHVuOfoM/zrza9HC03yyoU4S7N" +
            "ym/mopNX6XsfoGAx8nb3n+RkR6faDG1WfPoOn54rVg061P8Ayyf8h/jWzHazKFLlIuvQdfzz+laMFsuQRJI+eu3I" +
            "x+eP0rgqww0alpUop6aOMV22Tk5P7vwPv8BjpWXvH//Q+c9Ps844rpzEbaJdg+d+Bnt6mpdLss44rYS0M923HCfK" +
            "M+3X9c19NleLqYfK4yoaVKjUU+3Vv5LRdm0z89wuMTnq9EZtjpgA3MMAckmtWKOSRtlsNqdN2OT/AIfzrSNq0kgt" +
            "k+4uN2O5/wDrfzrUS32f6Pbj5ujMO3sPf+X16ZTxEKEHQoNxhF2bXxTl/LHy7v8AJLX73A4xtpsyobGC3O0ruf8A" +
            "uj+p7VrxWsxXc5EMfoOvr165+laEVktvtjjUNIex6Ae9acVkqNmXMsvHy+gP8vpXlTxEqSdNJQS0aTaS8pSXvTlb" +
            "eMbX7J6H6BgcZezuZdtZJgC3i3H1YYH5df5VqxW54Bctk5xFjj8R/jWmtq2AsvJP/LNOB68//X/CtOK2KgIfkP8A" +
            "dT73bqe36ZryKmJVO8YvlS0t8K9LJpf+BSlJ/wAuyP0DA4y9tT//0eI0u1CR+Yw4UZOPatWwtfIgM23JUcfU8D9a" +
            "u2dsVs3ZR1AH5nH9a2Us8rDCAOTuPrxwP5mjC4t08Lh5R+KFNtes5KKfnZq9vI/BsHjLyevX8jMtrT7PACg+duF/" +
            "qfwrVt7T7Oqxxr+8YZHHAHrWpHaqZmdv9XCMfj36988VoW9qyL5pH72U/LxkD1/LtXNPEKlJKm7KCaTXRJ2lJdOa" +
            "cvdi+tl1SPvsDjb7mbBZ7cW9uPm6Mw7ew9/5fXpp29oF+SHCoOGkP9D/AF/KtOGy2jyU4RRmQj9R/j+VaUVqGCu6" +
            "4QfcTuT6n/PH8/FqYnltpZrTTaK6pPoltKS96UvdjZI/QcDjPMzYLRUX93+7jzjf3OfQdR/P6VqW9p5ajC+Up4HG" +
            "WP09P6etakVk4Pzcydf9lB/n/E++jDbA/OCRnOWI+Zu2FH+ce1edUxLptXVmttlba630tpdJr+9OUvdPv8DjL21P" +
            "/9LRtLbFoF253sB9O/8AStyK2CzM5X/VIByevf8ArirlnZ5touP4x/I1rx2ZxIGGd8m3Ppg5/pivmqGKqRw1GS3U" +
            "YtadoyaW3WTX/DH8oYLGLm3Mu3sfkitwOW+Y/QdP1/lWrFAN3mqOT8kf0Hfn8/0rSS15kIUncfKGe3GD/WtNLUKc" +
            "oPufIv8Avdz07friuCrifZrli7KO1u0bpW+SlLzlKPkj7/AYy9jMis1RfLwfLj+/juew/D+f0rVt7XDlsfvD69EX" +
            "/P8AiffSislj2jblYuw7sf8AD9Oa0o7TIIf5sEFjn7zdlGP8/lXlVMS6bT2t07WT2dtLapO3ScvilE/QMDjL9TPg" +
            "s0CKqr+77Du5H9P89cCtCK2BBfv03D+Sf4/j71ppaAj5zz0bH/oA/r+vetFLf227eOP4fZfVj3P+R4+Kx6iuiSX9" +
            "elteumuqanN/oGAxe2p//9k=");

    /** sips가 만든 16x16 PNG. */
    public static final byte[] PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAABAAAAAQCAIAAACQkWg2AAAAAXNSR0IArs4c6QAAAERlWElmTU0AKgAAAAgAAYdp" +
            "AAQAAAABAAAAGgAAAAAAA6ABAAMAAAABAAEAAKACAAQAAAABAAAAEKADAAQAAAABAAAAEAAAAAA0VXHyAAAAIElE" +
            "QVQoFWNkYGgQYGAgHrGA1JICRjUQE1qjoTQ4QgkAHgoCnl0iHnIAAAAASUVORK5CYII=");

    /** cwebp -q 70이 만든 16x16 손실 WEBP. */
    public static final byte[] WEBP = Base64.getDecoder().decode(
            "UklGRk4AAABXRUJQVlA4IEIAAADwAQCdASoQABAAAkA4JbACdAEPC/vL1QAA/vwDZRtIvMnLWzACVbi1n/BGpspA" +
            "aCBCf2pBs1f+PQtT/2mFQn5DAAA=");

    /** cwebp -lossless가 만든 16x16 무손실 WEBP. */
    public static final byte[] WEBP_LOSSLESS = Base64.getDecoder().decode(
            "UklGRi4AAABXRUJQVlA4TCIAAAAvD8ADALkyRPQ/dhHR/wCRtk0l3L/hwdOBGMCYAKoO1H8A");
}
