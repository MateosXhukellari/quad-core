package al.hackathon.onboarding.security;

import jakarta.servlet.DispatcherType;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.authority.mapping.GrantedAuthoritiesMapper;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.client.oidc.web.logout.OidcClientInitiatedLogoutSuccessHandler;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.oidc.user.OidcUserAuthority;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.util.matcher.AnyRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

/**
 * Login for the whole app (UI and API), in one of two modes ({@code app.auth.mode}):
 * <ul>
 *   <li><b>keycloak</b> (default): OIDC authorization-code login against realm {@code onboarding}; the {@code roles}
 *       claim becomes {@code ROLE_<name>}; logout ends the Keycloak session too (RP-initiated logout back to
 *       /welcome).</li>
 *   <li><b>local</b> (profile {@code local-users}): form login + HTTP Basic with the same demo users, roles and
 *       {@code case_id}, password {@code DEMO_PASSWORD}. No Keycloak needed, so the demo survives Keycloak being down.</li>
 * </ul>
 * Session cookie + CSRF on (cookie {@code XSRF-TOKEN} / header {@code X-XSRF-TOKEN}, which Angular's HttpClient sends
 * by itself). Requests with an {@code Authorization} header (Basic, scripts / CI) carry no cookie, so they skip CSRF.
 * Who may do what is enforced with {@code @PreAuthorize} on the controllers and {@link CurrentUser} for case ownership.
 */
@Configuration
@EnableMethodSecurity
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class SecurityConfig {

    private static final RequestMatcher API = PathPatternRequestMatcher.withDefaults().matcher("/api/**");

    /** Where a page request without a session goes: the public landing page (#93), which has the Sign in button. */
    static final String WELCOME = "/welcome";

    /** After login everyone lands on their role's dashboard (#93), not on the case list. */
    static final String AFTER_LOGIN = "/my-dashboard";

    /**
     * Public: the landing page, the sign-in redirect, the Angular shell and its static files (no data in them) and
     * {@code GET /api/meta} (AI-mode badge). Everything else needs a login; API calls get a plain 401, pages are sent
     * to {@link #WELCOME}.
     */
    private static void common(HttpSecurity http) throws Exception {
        http
                .authorizeHttpRequests(a -> a
                        // #61: the SSE stream's async/error dispatches belong to a request already authorised
                        .dispatcherTypeMatchers(DispatcherType.ASYNC, DispatcherType.ERROR).permitAll()
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/error", "/login", "/favicon.ico")
                        .permitAll()
                        // #93 public front door: landing page, sign-in redirect, Angular shell + static assets
                        .requestMatchers(WELCOME, "/sign-in", "/index.html", "/*.js", "/*.css", "/media/**",
                                "/3rdpartylicenses.txt").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/meta").permitAll()
                        .requestMatchers("/actuator/**").denyAll()
                        .anyRequest().authenticated())
                // the API answers 401 instead of redirecting to a login page (the UI reloads to log in)
                .exceptionHandling(e -> e
                        .defaultAuthenticationEntryPointFor(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED), API)
                        .defaultAuthenticationEntryPointFor(new LoginUrlAuthenticationEntryPoint(WELCOME), AnyRequestMatcher.INSTANCE))
                .csrf(c -> c.spa().ignoringRequestMatchers(r -> r.getHeader("Authorization") != null));
    }

    // ---------------------------------------------------------------- keycloak (default)

    @Configuration
    @ConditionalOnExpression("'${app.auth.mode:keycloak}' != 'local'")
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    static class KeycloakLogin {

        @Bean
        SecurityFilterChain keycloakChain(HttpSecurity http, ClientRegistrationRepository clients,
                                          GrantedAuthoritiesMapper rolesMapper) throws Exception {
            common(http);
            OidcClientInitiatedLogoutSuccessHandler logout = new OidcClientInitiatedLogoutSuccessHandler(clients);
            logout.setPostLogoutRedirectUri("{baseUrl}" + WELCOME); // #93: logout ends on the landing page
            http
                    .oauth2Login(o -> o.userInfoEndpoint(u -> u.userAuthoritiesMapper(rolesMapper))
                            .defaultSuccessUrl(AFTER_LOGIN, true))
                    .logout(l -> l.logoutSuccessHandler(logout));
            return http.build();
        }

        /**
         * Built from settings instead of OIDC discovery, so the app starts even when Keycloak is not up yet, and so the
         * browser (front channel) and the app (back channel) can reach Keycloak at different addresses in Docker.
         */
        @Bean
        ClientRegistrationRepository clientRegistrations(AuthProperties auth) {
            AuthProperties.Keycloak kc = auth.keycloak();
            ClientRegistration keycloak = ClientRegistration.withRegistrationId("keycloak")
                    .clientId(kc.clientId())
                    .clientSecret(kc.clientSecret())
                    .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                    .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                    .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
                    .scope("openid", "profile", "email")
                    .authorizationUri(kc.frontChannel() + "/auth")
                    .tokenUri(kc.backChannel() + "/token")
                    .jwkSetUri(kc.backChannel() + "/certs")
                    .userInfoUri(kc.backChannel() + "/userinfo")
                    .userNameAttributeName("preferred_username")
                    .issuerUri(kc.issuer())
                    .providerConfigurationMetadata(Map.of("end_session_endpoint", kc.frontChannel() + "/logout"))
                    .clientName("Keycloak")
                    .build();
            return new InMemoryClientRegistrationRepository(keycloak);
        }

        /** Keycloak realm roles (ID-token claim {@code roles}) → {@code ROLE_<name>} for the six known roles. */
        @Bean
        GrantedAuthoritiesMapper rolesMapper() {
            return authorities -> {
                Set<GrantedAuthority> mapped = new HashSet<>();
                for (GrantedAuthority a : authorities) {
                    if (a instanceof OidcUserAuthority oidc) {
                        mapped.addAll(roleAuthorities(oidc.getIdToken().getClaimAsStringList("roles")));
                        if (oidc.getUserInfo() != null) {
                            mapped.addAll(roleAuthorities(oidc.getUserInfo().getClaimAsStringList("roles")));
                        }
                    }
                }
                return mapped;
            };
        }
    }

    static Collection<GrantedAuthority> roleAuthorities(List<String> roles) {
        if (roles == null) {
            return List.of();
        }
        return roles.stream()
                .map(r -> Role.fromAuthority("ROLE_" + r))
                .filter(java.util.Objects::nonNull)
                .map(r -> (GrantedAuthority) new SimpleGrantedAuthority(r.authority()))
                .toList();
    }

    // ---------------------------------------------------------------- local fallback

    @Configuration
    @ConditionalOnExpression("'${app.auth.mode:keycloak}' == 'local'")
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    static class LocalLogin {

        @Bean
        SecurityFilterChain localChain(HttpSecurity http) throws Exception {
            common(http);
            http
                    .formLogin(f -> f.defaultSuccessUrl(AFTER_LOGIN, true))
                    .httpBasic(Customizer.withDefaults())
                    .logout(l -> l.logoutSuccessUrl(WELCOME));
            return http.build();
        }

        /** The same demo users, roles and case ids as the Keycloak realm; password from {@code DEMO_PASSWORD}. */
        @Bean
        UserDetailsService demoUsers(AuthProperties auth) {
            if (auth.demoPassword() == null || auth.demoPassword().isBlank()) {
                throw new IllegalStateException("app.auth.mode=local needs DEMO_PASSWORD (see .env.example)");
            }
            PasswordEncoder encoder = PasswordEncoderFactories.createDelegatingPasswordEncoder();
            String hash = encoder.encode(auth.demoPassword());
            return new InMemoryUserDetailsManager(DemoUsers.ALL.stream()
                    .map(u -> User.withUsername(u.username()).password(hash).roles(u.role().name()).build())
                    .toList());
        }
    }
}
