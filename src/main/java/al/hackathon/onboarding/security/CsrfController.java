package al.hackathon.onboarding.security;

import java.util.Map;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/csrf}: the CSRF token for a plain HTML form POST (the sidebar's Log out, #95).
 * <p>
 * Angular's HttpClient sends the raw {@code XSRF-TOKEN} cookie as a header, which the SPA CSRF handler accepts. A form
 * can only send a parameter, and for parameters the handler expects the XOR-masked (BREACH-safe) value, which is what
 * {@link CsrfToken#getToken()} returns here. Logged-in users only, like every other {@code /api} endpoint.
 */
@RestController
public class CsrfController {

    @GetMapping("/api/csrf")
    public Map<String, String> csrf(CsrfToken token) {
        return Map.of("parameterName", token.getParameterName(), "token", token.getToken());
    }
}
