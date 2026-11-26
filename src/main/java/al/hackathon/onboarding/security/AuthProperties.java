package al.hackathon.onboarding.security;

import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Login settings.
 *
 * @param mode         {@code keycloak} (default, OIDC login) or {@code local} (form login with the demo users, no
 *                     Keycloak; also switched on by profile {@code local-users})
 * @param demoPassword password of the demo users in local mode ({@code DEMO_PASSWORD}); never committed
 * @param keycloak     where Keycloak is
 */
@ConfigurationProperties(prefix = "app.auth")
public record AuthProperties(@DefaultValue("keycloak") String mode, @DefaultValue("") String demoPassword,
                             @DefaultValue Keycloak keycloak) {

    public boolean local() {
        return "local".equals(mode.strip().toLowerCase(Locale.ROOT));
    }

    /** Badge text: "Keycloak" or "Local fallback". */
    public String label() {
        return local() ? "Local fallback" : "Keycloak";
    }

    /**
     * @param url          Keycloak as the browser sees it ({@code KEYCLOAK_URL}); also the token issuer
     * @param internalUrl  Keycloak as the app sees it for back-channel calls; blank = {@code url}
     *                     ({@code KEYCLOAK_INTERNAL_URL}, e.g. http://keycloak:8080 inside docker compose)
     * @param realm        realm name
     * @param clientId     confidential client of this app
     * @param clientSecret its secret ({@code KC_CLIENT_SECRET}); never committed
     */
    public record Keycloak(@DefaultValue("http://localhost:8081") String url, @DefaultValue("") String internalUrl,
                           @DefaultValue("onboarding") String realm, @DefaultValue("onboarding-copilot") String clientId,
                           @DefaultValue("") String clientSecret) {

        public String issuer() {
            return trim(url) + "/realms/" + realm;
        }

        /** Base for back-channel endpoints (token, keys, userinfo). */
        public String backChannel() {
            String base = internalUrl == null || internalUrl.isBlank() ? url : internalUrl;
            return trim(base) + "/realms/" + realm + "/protocol/openid-connect";
        }

        /** Base for front-channel endpoints the browser is sent to (login, logout). */
        public String frontChannel() {
            return issuer() + "/protocol/openid-connect";
        }

        private static String trim(String s) {
            return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
        }
    }
}
