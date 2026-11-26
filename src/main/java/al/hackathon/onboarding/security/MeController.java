package al.hackathon.onboarding.security;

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

    public record Me(String username, String displayName, Set<Role> roles, Role role, String roleLabel, String caseId,
                     String authMode, List<String> permissions) {
    }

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
        return new Me(u.username(), u.displayName(), u.roles(), role, role == null ? null : role.label(), u.caseId(),
                auth.label(), permissions(u));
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
