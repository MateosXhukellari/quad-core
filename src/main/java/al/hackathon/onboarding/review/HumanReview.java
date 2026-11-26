package al.hackathon.onboarding.review;

import al.hackathon.onboarding.domain.CaseAnalysis;
import al.hackathon.onboarding.domain.CoordinatorDecision;
import al.hackathon.onboarding.domain.DecisionRequest;
import java.util.List;
import java.util.Optional;

/**
 * Agent 7 — Human Review. The ONLY component that changes a case's official readiness status.
 * Override needs a level and a reason; request-info needs a reason; every decision stores the AI suggestion
 * it was made against (audit).
 */
public interface HumanReview {

    /** @throws InvalidDecisionException when the request breaks a rule (e.g. override without reason) */
    CoordinatorDecision decide(CaseAnalysis analysis, DecisionRequest request);

    /** Latest decision that set a level (REQUEST_INFO does not change the status). */
    Optional<CoordinatorDecision> officialDecision(String caseId);

    List<CoordinatorDecision> history(String caseId);

    class InvalidDecisionException extends RuntimeException {
        public InvalidDecisionException(String message) {
            super(message);
        }
    }
}
