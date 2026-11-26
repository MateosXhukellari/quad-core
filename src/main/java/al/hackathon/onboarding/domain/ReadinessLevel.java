package al.hackathon.onboarding.domain;

import java.util.Locale;
import java.util.Optional;

/** KT / readiness levels (Starter Pack section 8, plus copilot-only levels). Ordered by rank. */
public enum ReadinessLevel {
    NOT_STARTED(0, "Not Started"),
    PRE_ONBOARDING(1, "Pre-Onboarding"),
    SHADOWING(2, "Shadowing"),
    SUPPORTED_EXECUTION(3, "Supported Execution"),
    PARTIALLY_READY(4, "Partially Ready"),
    READY_WITH_SUPPORT(5, "Ready with Support"),
    FINAL_READY(6, "Independent / Final Ready"),
    CANNOT_ASSESS(-1, "Cannot Assess");

    private final int rank;
    private final String label;

    ReadinessLevel(int rank, String label) {
        this.rank = rank;
        this.label = label;
    }

    public int rank() {
        return rank;
    }

    public String label() {
        return label;
    }

    public boolean isAbove(ReadinessLevel other) {
        return rank > other.rank;
    }

    /** Lower of the two levels; used to apply caps. CANNOT_ASSESS is never capped upwards. */
    public ReadinessLevel cappedAt(ReadinessLevel cap) {
        if (this == CANNOT_ASSESS) {
            return this;
        }
        return this.rank > cap.rank ? cap : this;
    }

    public static Optional<ReadinessLevel> parse(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String key = raw.trim().toUpperCase(Locale.ROOT).replaceAll("[\\s\\-/]+", "_");
        for (ReadinessLevel l : values()) {
            if (l.name().equals(key)) {
                return Optional.of(l);
            }
        }
        return fromTrackerStatus(raw);
    }

    /**
     * Readiness level implied by a free-text tracker status. Statuses that are not a readiness level
     * ("On Track", "Blocked") return empty: they say nothing verifiable about KT progress.
     */
    public static Optional<ReadinessLevel> fromTrackerStatus(String status) {
        if (status == null) {
            return Optional.empty();
        }
        return switch (status.trim().toLowerCase(Locale.ROOT)) {
            case "not started" -> Optional.of(NOT_STARTED);
            case "pre-onboarding", "pre onboarding", "access pending" -> Optional.of(PRE_ONBOARDING);
            case "shadowing", "kt started" -> Optional.of(SHADOWING);
            case "supported execution" -> Optional.of(SUPPORTED_EXECUTION);
            case "partially ready" -> Optional.of(PARTIALLY_READY);
            case "ready with support" -> Optional.of(READY_WITH_SUPPORT);
            case "ready", "final ready", "independent", "closed" -> Optional.of(FINAL_READY);
            default -> Optional.empty();
        };
    }
}
