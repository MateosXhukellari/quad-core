package al.hackathon.onboarding.domain;

/** Access life-cycle (Starter Pack section 7). An account is complete only when USABLE. */
public enum AccessState {
    REQUESTED, APPROVED, PROVISIONED, USABLE
}
