package al.hackathon.onboarding.readiness;

import al.hackathon.onboarding.domain.ChecklistResult;
import al.hackathon.onboarding.domain.Conflict;
import al.hackathon.onboarding.domain.Finding;
import al.hackathon.onboarding.domain.ReadinessAssessment;
import al.hackathon.onboarding.rules.CaseContext;
import java.util.List;

/**
 * Agent 5 — Readiness Assessor. Proposes a SUGGESTED level with confidence and supporting / contradicting /
 * missing evidence. Never a decision: only {@link al.hackathon.onboarding.review.HumanReview} changes the status.
 */
public interface ReadinessAssessor {

    ReadinessAssessment assess(CaseContext ctx, List<Finding> findings, List<Conflict> conflicts, List<ChecklistResult> checklist);
}
