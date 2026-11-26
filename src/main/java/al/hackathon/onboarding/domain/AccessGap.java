package al.hackathon.onboarding.domain;

/** Why an account is not yet usable; drives the owner mapping. */
public enum AccessGap {
    NONE, AWAITING_APPROVAL, NOT_PROVISIONED, UNCONFIRMED_USE, UNKNOWN
}
