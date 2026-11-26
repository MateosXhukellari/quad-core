package al.hackathon.onboarding.domain;

import java.util.Locale;
import java.util.Optional;

/**
 * Canonical value of an ACCESS_STATE fact, as stated in the evidence, mapped onto the access life-cycle.
 * Deliberately conservative: "active" only proves PROVISIONED, never USABLE (assumption A5).
 */
public enum AccessSignal {
    REQUESTED(AccessState.REQUESTED, AccessGap.UNKNOWN),
    PENDING(AccessState.REQUESTED, AccessGap.UNKNOWN),
    AWAITING_APPROVAL(AccessState.REQUESTED, AccessGap.AWAITING_APPROVAL),
    APPROVED(AccessState.APPROVED, AccessGap.NOT_PROVISIONED),
    NOT_PROVISIONED(AccessState.REQUESTED, AccessGap.NOT_PROVISIONED),
    PROVISIONED(AccessState.PROVISIONED, AccessGap.UNCONFIRMED_USE),
    ACTIVE(AccessState.PROVISIONED, AccessGap.UNCONFIRMED_USE),
    USABLE(AccessState.USABLE, AccessGap.NONE);

    private final AccessState reached;
    private final AccessGap gap;

    AccessSignal(AccessState reached, AccessGap gap) {
        this.reached = reached;
        this.gap = gap;
    }

    public AccessState reached() {
        return reached;
    }

    public AccessGap gap() {
        return gap;
    }

    public static Optional<AccessSignal> parse(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String key = raw.trim().toUpperCase(Locale.ROOT).replaceAll("[\\s\\-]+", "_");
        for (AccessSignal s : values()) {
            if (s.name().equals(key)) {
                return Optional.of(s);
            }
        }
        return Optional.empty();
    }
}
