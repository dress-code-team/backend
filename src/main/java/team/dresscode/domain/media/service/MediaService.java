package team.dresscode.domain.media.service;

import org.springframework.stereotype.Service;

import team.dresscode.common.response.ApiException;
import team.dresscode.common.response.ErrorCode;
import team.dresscode.common.storage.ImageStorage;
import team.dresscode.domain.media.repository.MediaRepository;

@Service
public class MediaService {
    /** 조회 쪽이 이 폴더의 파일만 첨부 사진으로 읽는다. */
    private static final String FOLDER = "fittings";
    private static final long MAX_BYTES = 10 * 1024 * 1024;

    public record Uploaded(long mediaId, String url) {}

    private final MediaRepository media;
    private final ImageStorage storage;

    MediaService(MediaRepository media, ImageStorage storage) {
        this.media = media;
        this.storage = storage;
    }

    public Uploaded upload(long userId, byte[] content) {
        if (content.length == 0) {
            throw ApiException.badRequest("빈 파일은 올릴 수 없습니다.");
        }
        if (content.length > MAX_BYTES) {
            throw new ApiException(ErrorCode.MEDIA4002);
        }
        var type = PhotoType.of(content).orElseThrow(() -> new ApiException(ErrorCode.MEDIA4001));
        var key = storage.save(FOLDER, type.extension, content);
        try {
            long mediaId = media.insert(userId, key, type.mimeType, content.length);
            // 주소에는 저장 위치를 드러내지 않는다. 소유자를 확인하는 조회 API가 읽는다.
            return new Uploaded(mediaId, storage.urlOf(FOLDER + "/" + mediaId));
        } catch (RuntimeException e) {
            storage.delete(key);
            throw e;
        }
    }
}
