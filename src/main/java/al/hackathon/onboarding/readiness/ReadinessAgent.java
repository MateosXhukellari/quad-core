package al.hackathon.onboarding.readiness;

import al.hackathon.onboarding.domain.ChecklistResult;
import al.hackathon.onboarding.domain.Conflict;
import al.hackathon.onboarding.domain.Finding;
import al.hackathon.onboarding.domain.ReadinessAssessment;
import al.hackathon.onboarding.rules.CaseContext;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Agent 5 as wired in Spring: the rules ({@link RuleBasedReadinessAssessor}) decide level and confidence, then
 * {@link ReadinessRationaleWriter} (LLM, validated, offline template) writes the rationale. The writer cannot change
 * the level, the confidence or the evidence lists.
 */
@Component
public class ReadinessAgent implements ReadinessAssessor {

    private final RuleBasedReadinessAssessor rules = new RuleBasedReadinessAssessor();
    private final ReadinessRationaleWriter writer;

    public ReadinessAgent(ReadinessRationaleWriter writer) {
        this.writer = writer;
    }

    @Override
    public ReadinessAssessment assess(CaseContext ctx, List<Finding> findings, List<Conflict> conflicts, List<ChecklistResult> checklist) {
        return writer.explain(ctx, rules.assess(ctx, findings, conflicts, checklist));
    }
}
