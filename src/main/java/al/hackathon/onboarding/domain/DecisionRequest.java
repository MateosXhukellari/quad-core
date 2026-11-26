package al.hackathon.onboarding.domain;

/** What the coordinator submits. {@code overrideLevel} only for OVERRIDE. */
public record DecisionRequest(DecisionType type, ReadinessLevel overrideLevel, String reason, String decidedBy) {
}
