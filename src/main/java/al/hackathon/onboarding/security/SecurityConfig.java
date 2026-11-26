package al.hackathon.onboarding.security;

import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.AuthenticationEntryPoint;

/**
 * #59. {@code app.security.mode=off} (default): everything is open and {@link CurrentUserResolver} uses the dev headers,
 * so a fresh clone and the offline demo need no Keycloak. {@code keycloak}: every {@code /api/**} call needs a valid
 * Keycloak JWT (issuer {@code KEYCLOAK_ISSUER_URI}); the Angular app, static files and health stay public.
 * Role and case checks live in {@link CaseAccess}, the same in both modes.
 */
@Configuration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class SecurityConfig {

    @Bean
    SecurityFilterChain api(HttpSecurity http, @Value("${app.security.mode:off}") String mode) throws Exception {
        http.csrf(c -> c.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(b -> b.disable())
                .formLogin(f -> f.disable());
        if (SecurityMode.parse(mode) == SecurityMode.KEYCLOAK) {
            AuthenticationEntryPoint unauthenticated = (request, response, e) -> {
                response.setStatus(HttpStatus.UNAUTHORIZED.value());
                response.setHeader("WWW-Authenticate", "Bearer");
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.getWriter().write("{\"error\":\"unauthenticated\",\"message\":\"A valid Keycloak bearer token is required\"}");
            };
            http.authorizeHttpRequests(a -> a
                            // SSE (#61) completes on an async dispatch; the original request was already authenticated
                            .dispatcherTypeMatchers(DispatcherType.ASYNC, DispatcherType.ERROR).permitAll()
                            .requestMatchers("/actuator/health/**", "/actuator/health").permitAll()
                            .requestMatchers("/api/**").authenticated()
                            .anyRequest().permitAll())
                    .oauth2ResourceServer(o -> o.jwt(Customizer.withDefaults()).authenticationEntryPoint(unauthenticated))
                    .exceptionHandling(e -> e.authenticationEntryPoint(unauthenticated));
        } else {
            http.authorizeHttpRequests(a -> a.anyRequest().permitAll());
        }
        return http.build();
    }
}
