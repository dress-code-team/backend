package team.dresscode.domain.design.service;

import java.time.Duration;

import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 취향 탐색용 기본 이미지 파일을 내준다.
 * 파일이 애플리케이션에 들어 있어 빈 서버에서도 바로 열리고, 저장 폴더에 따로 올리지 않아도 된다.
 * 시드 데이터(V10)의 image_key가 "designs/curated/파일이름"이라 화면 주소는 다른 이미지와 같은 규칙으로 만들어진다.
 */
@Configuration
class CuratedDesignImages implements WebMvcConfigurer {
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // 파일을 바꿀 때는 이름도 새로 지어야 브라우저가 예전 이미지를 계속 쓰지 않는다.
        registry.addResourceHandler("/files/designs/curated/**")
                .addResourceLocations("classpath:/curated-designs/")
                .setCacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable());
    }
}
