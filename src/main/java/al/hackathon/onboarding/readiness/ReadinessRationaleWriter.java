package al.hackathon.onboarding.readiness;

import al.hackathon.onboarding.ai.GuardedLlm;
import al.hackathon.onboarding.domain.EvidenceRef;
import al.hackathon.onboarding.domain.ReadinessAssessment;
import al.hackathon.onboarding.rules.CaseContext;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * LLM part of agent 5: writes the readiness rationale for an assessment the rules have ALREADY made.
 * Only {@link ReadinessAssessment#rationale()} and its origin change; level, confidence and evidence never do.
 * OFFLINE (or after two invalid answers) the rule-written rationale is kept.
 *
 * <p>Usage from the Readiness Assessor (#8): {@code writer.explain(ctx, ruleBasedAssessor.assess(...))}.
 */
@Component
public class ReadinessRationaleWriter {

    public static final String AGENT = "ReadinessAssessor.rationale";
    static final int MAX_WORDS = 110;

    private final GuardedLlm llm;

    public ReadinessRationaleWriter(GuardedLlm llm) {
        this.llm = llm;
    }

    public ReadinessAssessment explain(CaseContext ctx, ReadinessAssessment a) {
        Set<String> allowed = new HashSet<>(ctx.evidence().stream().map(e -> e.id()).toList());
        GuardedLlm.TextResult r = llm.text(ctx.caseId(), AGENT, "readiness-rationale", Map.ofEntries(
                        Map.entry("employee", ctx.employee().name()),
                        Map.entry("case_id", ctx.caseId()),
                        Map.entry("tracker_status", String.valueOf(ctx.employee().trackerStatus())),
                        Map.entry("last_update", String.valueOf(ctx.employee().lastUpdate())),
                        Map.entry("as_of", ctx.referenceDate().toString()),
                        Map.entry("level", a.suggestedLevel().label()),
                        Map.entry("confidence", a.confidence().name()),
                        Map.entry("basis", String.valueOf(a.basis())),
                        Map.entry("rules", a.rulesApplied() == null ? "(none)" : String.join("; ", a.rulesApplied())),
                        Map.entry("supporting", refs(a.supportingEvidence())),
                        Map.entry("contradicting", refs(a.contradictingEvidence())),
                        Map.entry("missing", a.missingEvidence() == null || a.missingEvidence().isEmpty()
                                ? "(none)" : String.join("; ", a.missingEvidence()))),
                text -> GuardedLlm.checkExplanation(text, MAX_WORDS, allowed),
                () -> a.rationale() == null ? "" : a.rationale());
        return a.withRationale(r.text(), r.origin());
    }

    private static String refs(List<EvidenceRef> refs) {
        return refs == null || refs.isEmpty() ? "(none)" : refs.stream()
                .map(r -> "[" + r.evidenceId() + "] " + r.source() + ": \"" + r.quote() + "\"")
                .collect(Collectors.joining("; "));
    }
}
