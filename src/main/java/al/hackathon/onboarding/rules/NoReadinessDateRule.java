package al.hackathon.onboarding.rules;

import al.hackathon.onboarding.domain.Fact;
import al.hackathon.onboarding.domain.FactType;
import al.hackathon.onboarding.domain.Finding;
import al.hackathon.onboarding.domain.FindingType;
import al.hackathon.onboarding.domain.Severity;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;

/** Evidence explicitly says there is no (final) readiness date / review scheduled. MEDIUM. */
@Component
public final class NoReadinessDateRule implements GapRule {

    @Override
    public FindingType type() {
        return FindingType.NO_READINESS_DATE;
    }

    @Override
    public List<Finding> evaluate(CaseContext ctx) {
        return ctx.facts(FactType.MISSING_INFO).stream()
                .filter(f -> f.subject().toLowerCase(Locale.ROOT).contains("readiness date"))
                .findFirst()
                .map(f -> List.of(finding(ctx, f)))
                .orElse(List.of());
    }

    private Finding finding(CaseContext ctx, Fact f) {
        return new Finding(findingId(ctx, null), ctx.caseId(), type(), null, Severity.MEDIUM,
                "No date for the final readiness review",
                f.sourceRole().label() + " on " + f.date() + ": \"" + f.quote() + "\" — checklist item C08 cannot be met.",
                List.of(f.evidenceId()));
    }
}
