package team.dresscode.domain.media.controller;

import java.io.IOException;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import team.dresscode.common.response.ApiResponse;
import team.dresscode.domain.media.controller.dto.MediaUploaded;
import team.dresscode.domain.media.service.MediaService;

@RestController
@SecurityRequirement(name = "bearer")
class MediaController {
    private final MediaService media;

    MediaController(MediaService media) {
        this.media = media;
    }

    @PostMapping(path = "/media", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "사진 업로드", description = "JPG, PNG, WEBP. 10MB 이하. 받은 mediaId를 드레스 기록의 photoMediaIds에 넣는다.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "COMMON201",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400",
            description = "MEDIA4001: 지원하지 않는 형식, MEDIA4002: 10MB 초과, COMMON400: 파일이 없거나 비어 있음",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
            description = "AUTH401, AUTH4011, AUTH4012",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "415",
            description = "COMMON415: multipart/form-data가 아님",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    // 응답 상세 명세는 Notion API 문서(DocumentedInNotion, context openapi.yaml의 /media 항목)에 있고,
    // MEDIA5031·503은 Notion 반영 대상이다.
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "503",
            description = "MEDIA5031: 서버의 저장 공간이 부족함. 잠시 후 다시 시도",
            content = @Content(schema = @Schema(implementation = ApiResponse.class)))
    ApiResponse<MediaUploaded> upload(@AuthenticationPrincipal Jwt jwt, @RequestPart("file") MultipartFile file)
            throws IOException {
        var uploaded = media.upload(Long.parseLong(jwt.getSubject()), file.getBytes());
        return ApiResponse.created("사진을 올렸습니다.", new MediaUploaded(uploaded.mediaId(), uploaded.url()));
    }
}
