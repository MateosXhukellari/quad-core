package al.hackathon.onboarding.followup;

/** #97: lifecycle of a follow-up. DONE and CANCELLED are final. */
public enum FollowUpStatus {
    OPEN, ACKNOWLEDGED, DONE, CANCELLED;

    public boolean isOpen() {
        return this == OPEN || this == ACKNOWLEDGED;
    }
}
