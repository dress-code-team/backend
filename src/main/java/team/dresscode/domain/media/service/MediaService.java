package team.dresscode.domain.media.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import team.dresscode.common.response.ApiException;
import team.dresscode.common.response.ErrorCode;
import team.dresscode.common.storage.DiskGuard;
import team.dresscode.common.storage.ImageStorage;
import team.dresscode.common.storage.StorageFullException;
import team.dresscode.domain.media.repository.MediaRepository;
import team.dresscode.domain.member.service.MemberLock;
import team.dresscode.domain.tour.service.FittingFileCleanup;

@Service
public class MediaService {
    /** 조회 쪽이 이 폴더의 파일만 첨부 사진으로 읽는다. */
    private static final String FOLDER = "fittings";
    private static final long MAX_BYTES = 10 * 1024 * 1024;

    public record Uploaded(long mediaId, String url) {}

    private final MediaRepository media;
    private final ImageStorage storage;

    private final MemberLock members;
    private final TransactionTemplate transaction;
    private final FittingFileCleanup cleanup;
    private final DiskGuard disk;

    MediaService(MediaRepository media, ImageStorage storage, MemberLock members, TransactionTemplate transaction,
            FittingFileCleanup cleanup, DiskGuard disk) {
        this.media = media;
        this.storage = storage;
        this.members = members;
        this.transaction = transaction;
        this.cleanup = cleanup;
        this.disk = disk;
    }

    public Uploaded upload(long userId, byte[] content) {
        if (content.length == 0) {
            throw ApiException.badRequest("빈 파일은 올릴 수 없습니다.");
        }
        if (content.length > MAX_BYTES) {
            throw new ApiException(ErrorCode.MEDIA4002);
        }
        var type = PhotoType.of(content).orElseThrow(() -> new ApiException(ErrorCode.MEDIA4001));
        // 사진과 생성 이미지가 같은 볼륨을 쓴다. 사진을 먼저 막아 이미지 생성이 쓸 공간을 남긴다.
        if (!disk.hasRoomForPhoto(content.length)) {
            throw new ApiException(ErrorCode.MEDIA5031);
        }
        String key;
        try {
            key = storage.save(FOLDER, type.extension, content);
        } catch (StorageFullException e) {
            // 위 확인과 쓰기 사이에 공간이 찼다. 쓰다 만 파일은 저장소가 지웠다.
            throw new ApiException(ErrorCode.MEDIA5031);
        }
        try {
            long mediaId = transaction.execute(status -> {
                if (!members.hold(userId)) {
                    throw new ApiException(ErrorCode.AUTH4012);
                }
                return media.insert(userId, key, type.mimeType, content.length);
            });
            // 주소에는 저장 위치를 드러내지 않는다. 소유자를 확인하는 조회 API가 읽는다.
            return new Uploaded(mediaId, storage.urlOf(FOLDER + "/" + mediaId));
        } catch (RuntimeException e) {
            // 트랜잭션은 이미 끝났다. 못 지운 파일은 대기열에 남아 다시 지운다.
            cleanup.deleteOrEnqueue(key);
            throw e;
        }
    }
}
