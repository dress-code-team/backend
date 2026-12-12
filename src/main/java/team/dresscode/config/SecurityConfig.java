package team.dresscode.config;

import java.io.IOException;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.Http403ForbiddenEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandlerImpl;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.AnyRequestMatcher;
import team.dresscode.common.response.ApiResponse;
import tools.jackson.databind.ObjectMapper;

@Configuration
class SecurityConfig {
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, Environment environment, ObjectMapper json) throws Exception {
        var createFitting = PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/me/fittings");
        var trust = new AuthenticationTrustResolverImpl();
        http.exceptionHandling(errors -> errors
                .defaultAuthenticationEntryPointFor((request, response, cause) -> loginRequired(response, json), createFitting)
                .defaultAuthenticationEntryPointFor(new Http403ForbiddenEntryPoint(), AnyRequestMatcher.INSTANCE)
                // CSRF can reject an anonymous POST before authorization is evaluated.
                .defaultAccessDeniedHandlerFor((request, response, cause) -> loginRequired(response, json),
                        request -> createFitting.matches(request)
                                && !trust.isAuthenticated(SecurityContextHolder.getContext().getAuthentication()))
                .defaultAccessDeniedHandlerFor(new AccessDeniedHandlerImpl(), AnyRequestMatcher.INSTANCE));
        return http.authorizeHttpRequests(requests -> {
                requests.requestMatchers(createFitting).authenticated();
                requests.requestMatchers("/actuator/health").permitAll();
                if (environment.matchesProfiles("local")) {
                    requests.requestMatchers(HttpMethod.GET, "/swagger-ui.html", "/swagger-ui/**",
                            "/v3/api-docs", "/v3/api-docs/swagger-config").permitAll();
                }
                requests.anyRequest().denyAll();
            })
            .build();
    }

    private static void loginRequired(HttpServletResponse response, ObjectMapper json) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json");
        response.getOutputStream().write(json.writeValueAsBytes(ApiResponse.error("AUTH401", "로그인이 필요합니다.")));
    }
}
