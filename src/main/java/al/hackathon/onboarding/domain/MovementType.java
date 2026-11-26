package al.hackathon.onboarding.domain;

public enum MovementType {
    NEW_HIRE("New Hire"), REALLOCATION("Reallocation"), UNKNOWN("Unknown");

    private final String label;

    MovementType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static MovementType parse(String raw) {
        if (raw == null) {
            return UNKNOWN;
        }
        return switch (raw.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "new hire", "new_hire", "newhire" -> NEW_HIRE;
            case "reallocation", "re-allocation", "internal move" -> REALLOCATION;
            default -> UNKNOWN;
        };
    }
}
