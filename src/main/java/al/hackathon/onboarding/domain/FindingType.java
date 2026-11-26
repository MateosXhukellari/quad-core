package al.hackathon.onboarding.domain;

public enum FindingType {
    MISSING_PROJECT("Missing project"),
    MISSING_MANAGER("Missing manager"),
    STALE_STATUS("Stale tracker status"),
    UNANSWERED_REQUEST("Unanswered request"),
    ACCESS_INCOMPLETE("Access not usable"),
    UNVERIFIED_STATUS("Unverified tracker status"),
    NO_READINESS_DATE("No readiness date"),
    NO_KT_EVIDENCE("No KT evidence");

    private final String label;

    FindingType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
