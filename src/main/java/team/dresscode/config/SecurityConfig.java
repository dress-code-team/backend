package team.dresscode.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
class SecurityConfig {
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, Environment environment,
            SecurityErrorHandler errors) throws Exception {
        return http.authorizeHttpRequests(requests -> {
                requests.requestMatchers("/actuator/health").permitAll();
                requests.requestMatchers(HttpMethod.POST, "/auth/google", "/auth/refresh").permitAll();
                // 생성된 드레스 이미지. 파일 이름을 추측할 수 없게 만들어 주소를 아는 화면만 읽는다.
                requests.requestMatchers(HttpMethod.GET, "/files/designs/**").permitAll();
                if (environment.matchesProfiles("local")) {
                    requests.requestMatchers(HttpMethod.GET, "/swagger-ui.html", "/swagger-ui/**",
                            "/v3/api-docs", "/v3/api-docs/swagger-config").permitAll();
                    requests.requestMatchers(HttpMethod.POST, "/dev/token").permitAll();
                }
                requests.anyRequest().authenticated();
            })
            .oauth2ResourceServer(server -> server.jwt(Customizer.withDefaults()).bearerTokenResolver(bearerTokens())
                    .authenticationEntryPoint(errors).accessDeniedHandler(errors))
            .exceptionHandling(handling -> handling.authenticationEntryPoint(errors).accessDeniedHandler(errors))
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            // 토큰을 Authorization 헤더로 받는 전제. 쿠키로 정해지면 CSRF 방어를 다시 켠다.
            .csrf(csrf -> csrf.disable())
            .build();
    }

    /** 로그인과 갱신은 만료된 액세스 토큰이 헤더에 남아 있어도 처리한다. */
    private static BearerTokenResolver bearerTokens() {
        var header = new DefaultBearerTokenResolver();
        return request -> {
            var path = request.getRequestURI().substring(request.getContextPath().length());
            return path.equals("/auth/google") || path.equals("/auth/refresh") ? null : header.resolve(request);
        };
    }
}
