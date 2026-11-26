package al.hackathon.onboarding.security;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Resolves the {@link CurrentUser} of the running request (#59).
 * <ul>
 *   <li>{@code keycloak}: from the validated JWT. Claims {@code roles}, {@code display_name}, {@code case_id},
 *       {@code manager_name} (contract in #58); fallbacks {@code realm_access.roles}, {@code name}, {@code preferred_username}.</li>
 *   <li>{@code off} (default): a dev user, PMO_COORDINATOR unless the {@code X-Dev-*} headers say otherwise. The headers are
 *       ignored in keycloak mode, so they can never be used to impersonate anyone there.</li>
 * </ul>
 */
@Component
public class CurrentUserResolver {

    public static final String DEV_NAME = "Coordinator (dev)";

    private final SecurityMode mode;

    public CurrentUserResolver(@Value("${app.security.mode:off}") String mode) {
        this.mode = SecurityMode.parse(mode);
    }

    public SecurityMode mode() {
        return mode;
    }

    public CurrentUser current() {
        if (mode == SecurityMode.KEYCLOAK) {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.getPrincipal() instanceof Jwt jwt) {
                return fromJwt(jwt);
            }
            throw new ForbiddenException("No authenticated user");
        }
        return fromDevHeaders(currentRequest());
    }

    static CurrentUser fromJwt(Jwt jwt) {
        Set<Role> roles = roles(jwt.getClaim("roles"));
        if (roles.isEmpty() && jwt.getClaim("realm_access") instanceof Map<?, ?> realm) {
            roles = roles(realm.get("roles"));
        }
        String username = firstNonBlank(jwt.getClaimAsString("preferred_username"), jwt.getSubject());
        String name = firstNonBlank(jwt.getClaimAsString("display_name"), jwt.getClaimAsString("name"), username);
        return new CurrentUser(name, username, roles, blankToNull(jwt.getClaimAsString("case_id")),
                blankToNull(jwt.getClaimAsString("manager_name")));
    }

    static CurrentUser fromDevHeaders(HttpServletRequest request) {
        String rolesHeader = request == null ? null : request.getHeader("X-Dev-Roles");
        Set<Role> roles = rolesHeader == null ? Set.of() : roles(Arrays.asList(rolesHeader.split(",")));
        if (roles.isEmpty()) {
            roles = EnumSet.of(Role.PMO_COORDINATOR);
        }
        String name = firstNonBlank(header(request, "X-Dev-Name"), DEV_NAME);
        return new CurrentUser(name, "dev", roles, blankToNull(header(request, "X-Dev-Case-Id")),
                blankToNull(header(request, "X-Dev-Manager-Name")));
    }

    /** True when the name came from a dev header or a token (not the generic dev default). */
    public static boolean isNamed(CurrentUser user) {
        return !DEV_NAME.equals(user.name());
    }

    private static Set<Role> roles(Object claim) {
        Stream<?> raw = claim instanceof Collection<?> c ? c.stream()
                : claim instanceof String s ? Arrays.stream(s.split("[,\\s]+")) : Stream.empty();
        Set<Role> out = raw.filter(Objects::nonNull).map(Object::toString).map(Role::parse)
                .flatMap(java.util.Optional::stream).collect(Collectors.toCollection(() -> EnumSet.noneOf(Role.class)));
        return out;
    }

    private static HttpServletRequest currentRequest() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes a ? a.getRequest() : null;
    }

    private static String header(HttpServletRequest request, String name) {
        return request == null ? null : request.getHeader(name);
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return null;
    }

    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }

    /** For callers that hold a list of role names (e.g. tests). */
    static Set<Role> rolesOf(List<String> names) {
        return roles(names);
    }
}
