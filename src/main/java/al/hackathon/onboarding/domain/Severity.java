package al.hackathon.onboarding.domain;

public enum Severity {
    LOW, MEDIUM, HIGH;

    public static Severity max(Severity a, Severity b) {
        return a.ordinal() >= b.ordinal() ? a : b;
    }

    /** Business days from the reference date within which an action of this priority is due. */
    public int dueInBusinessDays() {
        return switch (this) {
            case HIGH -> 1;
            case MEDIUM -> 3;
            case LOW -> 5;
        };
    }
}
