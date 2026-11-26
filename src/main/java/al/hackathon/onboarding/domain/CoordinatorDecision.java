package al.hackathon.onboarding.domain;

import java.time.Instant;

/**
 * A human readiness decision, stored with the AI suggestion it was made against (audit).
 *
 * @param decidedLevel official level after this decision; null for REQUEST_INFO
 * @param aiSnapshot   compact text snapshot of the AI output at decision time
 */
public record CoordinatorDecision(
        Long id,
        String caseId,
        DecisionType decisionType,
        ReadinessLevel decidedLevel,
        String reason,
        String decidedBy,
        Instant decidedAt,
        ReadinessLevel aiSuggestedLevel,
        Confidence aiConfidence,
        String aiSnapshot,
        String trackerStatusAtDecision) {

    public boolean agreesWithAi() {
        return decidedLevel == aiSuggestedLevel;
    }
}
