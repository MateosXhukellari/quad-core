package al.hackathon.onboarding.conflict;

import al.hackathon.onboarding.ai.GuardedLlm;
import al.hackathon.onboarding.domain.Conflict;
import al.hackathon.onboarding.domain.Fact;
import al.hackathon.onboarding.rules.CaseContext;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/** LLM writes the one-paragraph human explanation of an already-resolved conflict. It cannot change the decision. */
@Component
public class ConflictExplainer {

    public static final String AGENT = "ConflictResolver.explain";
    private final GuardedLlm llm;

    public ConflictExplainer(GuardedLlm llm) {
        this.llm = llm;
    }

    public Conflict explain(CaseContext ctx, Conflict c) {
        String claims = Stream.concat(Stream.concat(Stream.of(c.winning()), c.supporting().stream()), c.rejected().stream())
                .map(cl -> "- " + cl.source().label() + " (weight " + cl.weight() + ", " + cl.date() + ", " + cl.evidenceId()
                        + "): " + cl.level().label() + " — \"" + cl.quote() + "\"")
                .collect(Collectors.joining("\n"));
        String context = ctx.facts().stream()
                .filter(f -> c.evidenceIds().contains(f.evidenceId()))
                .map(Fact::quote).distinct()
                .map(q -> "- \"" + q + "\"").collect(Collectors.joining("\n"));
        Set<String> allowed = new HashSet<>(ctx.evidence().stream().map(e -> e.id()).toList());
        GuardedLlm.TextResult r = llm.text(ctx.caseId(), AGENT, "conflict-explanation", Map.of(
                        "employee", ctx.employee().name(),
                        "case_id", ctx.caseId(),
                        "subject", c.subject(),
                        "resolved", c.resolvedLevel().label(),
                        "rule", c.ruleApplied(),
                        "note", c.note() == null ? "" : c.note(),
                        "claims", claims,
                        "context", context.isBlank() ? "(none)" : context),
                text -> GuardedLlm.checkExplanation(text, 120, allowed),
                () -> templateExplanation(ctx, c));
        return c.withExplanation(r.text(), r.origin());
    }

    /**
     * Deterministic explanation used OFFLINE and as the FALLBACK. If the resolver already wrote one, it is kept;
     * otherwise it is built from the winning / rejected claims. Every claim is cited as [evidenceId].
     */
    public static String templateExplanation(CaseContext ctx, Conflict c) {
        if (c.explanation() != null && !c.explanation().isBlank()) {
            return c.explanation();
        }
        StringBuilder sb = new StringBuilder();
        sb.append(c.winning().source().label()).append(" says ").append(c.winning().level().label())
                .append(" [").append(c.winning().evidenceId()).append("]");
        for (var r : c.rejected()) {
            sb.append("; ").append(r.source().label()).append(" says ").append(r.level().label())
                    .append(" [").append(r.evidenceId()).append("]");
        }
        sb.append(". ");
        if (c.requiresHuman()) {
            sb.append("Authority and date do not separate these claims, so the coordinator must decide.");
        } else {
            sb.append(c.winning().source().label()).append(" has higher authority for ").append(c.subject().toLowerCase())
                    .append(" (rule: ").append(c.ruleApplied()).append("), so the suggestion is ")
                    .append(c.resolvedLevel().label()).append(" until ").append(ctx.employee().firstName())
                    .append("'s readiness is validated by the technical owner.");
        }
        return sb.toString();
    }
}
