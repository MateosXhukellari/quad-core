package al.hackathon.onboarding.security;

import al.hackathon.onboarding.domain.EmployeeCase;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Component;

/**
 * The logged-in person, the same for both login modes: Keycloak (an {@link OidcUser} with claims {@code roles},
 * {@code case_id}, {@code name}) or the local fallback (a demo user from {@link DemoUsers}).
 */
@Component
public class CurrentUser {

    /**
     * @param caseId the employee's own case ({@code case_id}); null for every other role
     */
    public record AppUser(String username, String displayName, Set<Role> roles, String caseId) {

        public boolean has(Role role) {
            return roles.contains(role);
        }

        /** Employees see only their own case; every other role sees all cases (HR in a reduced form). */
        public boolean canSee(String caseIdToRead) {
            if (!roles.isEmpty() && roles.stream().allMatch(r -> r == Role.EMPLOYEE)) {
                return caseId != null && caseId.equals(caseIdToRead);
            }
            return true;
        }

        /** The role shown in the header and written to the audit log (most privileged first). */
        public Role primaryRole() {
            for (Role r : new Role[] {Role.PMO_COORDINATOR, Role.TECH_LEAD, Role.MANAGEMENT, Role.LINE_MANAGER, Role.HR,
                    Role.EMPLOYEE}) {
                if (roles.contains(r)) {
                    return r;
                }
            }
            return null;
        }

        /** e.g. {@code coordinator (PMO_COORDINATOR)}: the authenticated username + role on every audited action. */
        public String auditName() {
            Role r = primaryRole();
            return username + (r == null ? "" : " (" + r.name() + ")");
        }
    }

    public Optional<AppUser> get() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth.getPrincipal() == null || "anonymousUser".equals(auth.getPrincipal())) {
            return Optional.empty();
        }
        Set<Role> roles = EnumSet.noneOf(Role.class);
        for (GrantedAuthority a : auth.getAuthorities()) {
            Role r = Role.fromAuthority(a.getAuthority());
            if (r != null) {
                roles.add(r);
            }
        }
        String username = auth.getName();
        String displayName = null;
        String caseId = null;
        if (auth.getPrincipal() instanceof OidcUser oidc) {
            username = oidc.getPreferredUsername() != null ? oidc.getPreferredUsername() : oidc.getSubject();
            // #58: display_name is the app's name for the person; the standard name claim is the fallback
            displayName = oidc.getClaimAsString("display_name") != null ? oidc.getClaimAsString("display_name")
                    : oidc.getFullName();
            caseId = oidc.getClaimAsString("case_id");
        }
        Optional<DemoUsers.DemoUser> demo = DemoUsers.find(username);
        if (displayName == null || displayName.isBlank()) {
            displayName = demo.map(DemoUsers.DemoUser::displayName).orElse(username);
        }
        if (caseId == null) {
            caseId = demo.map(DemoUsers.DemoUser::caseId).orElse(null);
        }
        return Optional.of(new AppUser(username, displayName, roles, caseId));
    }

    public AppUser require() {
        return get().orElseThrow(() -> new AccessDeniedException("Not logged in"));
    }

    /** 403 unless the logged-in person may read this case (employees: only their own). */
    public void requireCase(String caseId) {
        AppUser u = require();
        if (!u.canSee(caseId)) {
            throw new AccessDeniedException("You can only see your own onboarding case.");
        }
    }

    public boolean canSee(EmployeeCase c) {
        return get().map(u -> u.canSee(c.caseId())).orElse(false);
    }
}
