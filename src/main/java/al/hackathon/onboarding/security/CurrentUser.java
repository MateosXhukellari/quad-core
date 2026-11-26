package al.hackathon.onboarding.security;

import java.util.Set;

/**
 * Who is calling (#59): built from the Keycloak token, or from the dev headers when {@code app.security.mode=off}.
 *
 * @param caseId      the employee's own case (EMPLOYEE only)
 * @param managerName the tracker "Manager" value this user is (LINE_MANAGER only)
 */
public record CurrentUser(String name, String username, Set<Role> roles, String caseId, String managerName) {

    public CurrentUser {
        roles = Set.copyOf(roles);
    }

    public boolean has(Role role) {
        return roles.contains(role);
    }

    public boolean hasAny(Role... any) {
        for (Role r : any) {
            if (roles.contains(r)) {
                return true;
            }
        }
        return false;
    }
}
