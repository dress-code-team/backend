package team.dresscode.domain.design.service;

/** 프롬프트로 이미지 한 장을 만든다. 실패하면 ImageGenerationException을 던진다. */
public interface ImageGenerator {
    /** 이미지 파일 내용과 형식. extension은 "webp"처럼 파일 확장자로 쓴다. */
    record GeneratedImage(byte[] content, String extension) {
    }

    GeneratedImage generate(String prompt);
}
