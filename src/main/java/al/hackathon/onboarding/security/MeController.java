package al.hackathon.onboarding.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import java.util.Map;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/me}: who is logged in, their role badge, the login mode badge ("Keycloak" / "Local fallback") and
 * what they may do, so the UI hides what the API would refuse anyway.
 */
@RestController
public class MeController {

    /**
     * @param name        same as {@code displayName} (role-dashboard contract, #59)
     * @param roles       role ids; a Technical Lead is listed as {@code TECHNICAL_LEAD} (the #59 contract the role
     *                    dashboards use) and {@code TECH_LEAD} (the realm role)
     * @param managerName the tracker "manager" a Line Manager stands for (claim {@code manager_name}, else the demo
     *                    mapping in {@link #DEMO_MANAGER}); null for everyone else
     */
    public record Me(String username, String displayName, String name, List<String> roles, Role role, String roleLabel,
                     String caseId, String managerName, String authMode, List<String> permissions) {
    }

    /** The demo line manager stands for Leo Marin's manager in the tracker (ONB-002). */
    static final Map<String, String> DEMO_MANAGER = Map.of("linemanager", "Sara Neri");

    private final CurrentUser current;
    private final AuthProperties auth;

    public MeController(CurrentUser current, AuthProperties auth) {
        this.current = current;
        this.auth = auth;
    }

    @GetMapping("/api/me")
    public Me me() {
        CurrentUser.AppUser u = current.require();
        Role role = u.primaryRole();
        return new Me(u.username(), u.displayName(), u.displayName(), contractRoles(u), role, role == null ? null : role.label(),
                u.caseId(), managerName(u), auth.label(), permissions(u));
    }

    /** Role ids, most privileged first; TECH_LEAD is also listed (first) as TECHNICAL_LEAD for the role dashboards. */
    static List<String> contractRoles(CurrentUser.AppUser u) {
        List<String> out = new ArrayList<>();
        for (Role r : new Role[] {Role.PMO_COORDINATOR, Role.TECH_LEAD, Role.MANAGEMENT, Role.LINE_MANAGER, Role.HR, Role.EMPLOYEE}) {
            if (u.has(r)) {
                if (r == Role.TECH_LEAD) {
                    out.add("TECHNICAL_LEAD");
                }
                out.add(r.name());
            }
        }
        return out;
    }

    static String managerName(CurrentUser.AppUser u) {
        if (!u.has(Role.LINE_MANAGER)) {
            return null;
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof OidcUser oidc && oidc.getClaimAsString("manager_name") != null) {
            return oidc.getClaimAsString("manager_name");
        }
        return DEMO_MANAGER.get(u.username());
    }

    /** Mirrors the {@code @PreAuthorize} rules on the controllers (see docs/spec/identity-access.md). */
    static List<String> permissions(CurrentUser.AppUser u) {
        List<String> p = new ArrayList<>();
        p.add(u.has(Role.EMPLOYEE) && u.roles().size() == 1 ? "cases:read:own"
                : u.has(Role.HR) && u.roles().size() == 1 ? "cases:read:hr" : "cases:read:all");
        if (u.has(Role.PMO_COORDINATOR)) {
            p.addAll(List.of("decisions:write", "cases:reanalyze", "actions:read", "drafts:copy", "ai:traces"));
        }
        if (u.has(Role.TECH_LEAD)) {
            p.addAll(List.of("validation:write", "ai:traces"));
        }
        if (u.has(Role.LINE_MANAGER)) {
            p.add("notes:write");
        }
        if (u.has(Role.PMO_COORDINATOR) || u.has(Role.MANAGEMENT)) {
            p.add("audit:read");
        }
        if (u.has(Role.MANAGEMENT)) {
            p.add("actions:read");
        }
        if (u.has(Role.PMO_COORDINATOR) || u.has(Role.HR)) {
            p.add("data-quality:read");
        }
        return p.stream().distinct().toList();
    }
}
