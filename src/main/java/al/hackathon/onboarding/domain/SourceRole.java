package al.hackathon.onboarding.domain;

import java.util.Locale;

/** Who said something. Used for the source-authority matrix and owner mapping. */
public enum SourceRole {
    PROJECT_MANAGER("Project Manager"),
    ACCESS_SUPPORT("Access Support"),
    APPLICATION_OWNER("Application Owner"),
    TECHNICAL_LEAD("Technical Lead"),
    TECHNICAL_MANAGER("Technical Manager"),
    KT_OWNER("KT Owner"),
    LINE_MANAGER("Line Manager"),
    PMO_COORDINATOR("PMO Coordinator"),
    PMO_TRACKER("PMO Tracker"),
    EMPLOYEE("Employee (self-report)"),
    HR("HR"),
    UNKNOWN("Unknown");

    private final String label;

    SourceRole(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** Lenient parse: "Technical Lead", "technical-lead" and "TECHNICAL_LEAD" all work; anything else is UNKNOWN. */
    public static SourceRole parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return UNKNOWN;
        }
        String key = raw.trim().toUpperCase(Locale.ROOT).replaceAll("[\\s\\-/]+", "_");
        for (SourceRole r : values()) {
            if (r.name().equals(key)) {
                return r;
            }
        }
        return UNKNOWN;
    }
}
