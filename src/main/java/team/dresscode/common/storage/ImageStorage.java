package team.dresscode.common.storage;

import java.util.Optional;

import org.springframework.core.io.Resource;

/** 이미지 파일을 저장하고 화면이 읽을 주소를 만든다. 지금은 서버 로컬, 배포 때 다른 저장소로 바꿀 수 있다. */
public interface ImageStorage {
    /** 파일을 저장하고 저장 위치(key)를 돌려준다. folder는 "designs"처럼 종류를 나누는 이름이다. */
    String save(String folder, String extension, byte[] content);

    /** 소유자 확인 후 읽는 비공개 첨부 파일. */
    Optional<Resource> readPhoto(String key);

    /** 생성된 디자인 이미지의 내용. 다른 폴더의 파일이거나 없으면 비어 있다. */
    Optional<byte[]> readDesign(String key);

    /** 저장한 파일을 지운다. 이미 없거나 지우지 못해도 예외를 던지지 않는다. */
    void delete(String key);

    /** 삭제됐거나 이미 없으면 true, 정리에 실패하면 false를 반환한다. */
    boolean tryDelete(String key);

    /** 저장 위치(key)를 화면이 읽을 수 있는 주소로 바꾼다. key가 없으면 null이다. */
    String urlOf(String key);
}
