package team.dresscode.domain.design.service;

/** 프롬프트로 이미지 한 장을 만든다. 실패하면 ImageGenerationException을 던진다. */
public interface ImageGenerator {
    /** 이미지 파일 내용과 형식. extension은 "webp"처럼 파일 확장자로 쓴다. */
    record GeneratedImage(byte[] content, String extension) {
    }

    GeneratedImage generate(String prompt);

    /** 이미 있는 그림(base)을 바탕으로 프롬프트가 말한 부분만 고친 그림 한 장을 만든다. */
    GeneratedImage edit(GeneratedImage base, String prompt);
}
