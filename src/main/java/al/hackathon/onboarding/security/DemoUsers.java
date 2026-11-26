package al.hackathon.onboarding.security;

import java.util.List;
import java.util.Optional;

/**
 * The fictional demo users, identical to {@code keycloak/realm-onboarding.json} (a test keeps them in sync). Used by
 * the {@code local} fallback (form login without Keycloak) and to look up {@code case_id} when a login does not carry
 * the claim. No passwords here: the password comes from {@code DEMO_PASSWORD} at run time.
 */
public final class DemoUsers {

    public record DemoUser(String username, String firstName, String lastName, Role role, String caseId) {
        public String displayName() {
            return firstName + " " + lastName;
        }
    }

    public static final List<DemoUser> ALL = List.of(
            new DemoUser("coordinator", "PMO", "Coordinator", Role.PMO_COORDINATOR, null),
            new DemoUser("techlead", "Technical", "Lead", Role.TECH_LEAD, null),
            // Sara Neri is Leo Marin's manager in employees.json, so her team dashboard is not empty (#58)
            new DemoUser("linemanager", "Sara", "Neri", Role.LINE_MANAGER, null),
            new DemoUser("hr", "HR", "Partner", Role.HR, null),
            new DemoUser("management", "Management", "Viewer", Role.MANAGEMENT, null),
            new DemoUser("leo.marin", "Leo", "Marin", Role.EMPLOYEE, "ONB-002"),
            new DemoUser("eva.stone", "Eva", "Stone", Role.EMPLOYEE, "ONB-005"));

    private DemoUsers() {
    }

    public static Optional<DemoUser> find(String username) {
        return ALL.stream().filter(u -> u.username().equals(username)).findFirst();
    }
}
