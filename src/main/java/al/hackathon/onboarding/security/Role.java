package al.hackathon.onboarding.security;

/**
 * The six stakeholder roles from the brief (§2). Realm roles in Keycloak realm {@code onboarding}; Spring authorities
 * {@code ROLE_<name>}. What each role may see and do: {@code docs/spec/identity-access.md}.
 */
public enum Role {
    /** Only their own case (token claim {@code case_id}): pending actions, access status, readiness expectations. */
    EMPLOYEE("Employee"),
    /** Case header, start / movement information and checklist items 1–3. */
    HR("HR"),
    /** All cases and the actions board; the final human decision (Accept / Override / Request info); re-analysis. */
    PMO_COORDINATOR("PMO Coordinator"),
    /** All cases; records the technical validation of readiness (weighted highest by the Conflict Resolver). */
    TECH_LEAD("Technical Lead"),
    /** All cases read-only; adds notes on practical blockers. */
    LINE_MANAGER("Line Manager"),
    /** Dashboard and risk overview, read-only. */
    MANAGEMENT("Management");

    private final String label;

    Role(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public String authority() {
        return "ROLE_" + name();
    }

    public static Role fromAuthority(String authority) {
        for (Role r : values()) {
            if (r.authority().equals(authority)) {
                return r;
            }
        }
        return null;
    }
}
