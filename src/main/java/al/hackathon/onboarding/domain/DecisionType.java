package al.hackathon.onboarding.domain;

public enum DecisionType {
    /** Coordinator agrees with the AI-suggested level; it becomes the official status. */
    ACCEPT,
    /** Coordinator sets a different level; a reason is mandatory. */
    OVERRIDE,
    /** Coordinator does not decide yet and asks for more information; the status does not change. */
    REQUEST_INFO
}
