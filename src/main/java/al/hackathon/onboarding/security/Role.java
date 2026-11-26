package al.hackathon.onboarding.security;

import java.util.Locale;
import java.util.Optional;

/** Keycloak realm roles for the role dashboards (#58, #59). */
public enum Role {
    EMPLOYEE, HR, PMO_COORDINATOR, TECHNICAL_LEAD, LINE_MANAGER, MANAGEMENT;

    /** Lenient: accepts "pmo_coordinator", "ROLE_PMO_COORDINATOR", "PMO-COORDINATOR". Unknown roles are ignored. */
    public static Optional<Role> parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String key = raw.trim().toUpperCase(Locale.ROOT).replace('-', '_');
        if (key.startsWith("ROLE_")) {
            key = key.substring(5);
        }
        try {
            return Optional.of(valueOf(key));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** Roles that see every case (#59 visibility rule). */
    public boolean seesAllCases() {
        return this != EMPLOYEE && this != LINE_MANAGER;
    }
}
