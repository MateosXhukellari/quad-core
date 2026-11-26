package al.hackathon.onboarding.rules;

import al.hackathon.onboarding.domain.Finding;
import al.hackathon.onboarding.domain.FindingType;
import al.hackathon.onboarding.domain.Severity;
import java.util.List;
import org.springframework.stereotype.Component;

/** No project in the tracker: role, KT owner and readiness cannot be assessed. Always HIGH. */
@Component
public final class MissingProjectRule implements GapRule {

    @Override
    public FindingType type() {
        return FindingType.MISSING_PROJECT;
    }

    @Override
    public List<Finding> evaluate(CaseContext ctx) {
        if (ctx.employee().project() != null) {
            return List.of();
        }
        return List.of(new Finding(findingId(ctx, null), ctx.caseId(), type(), null, Severity.HIGH,
                "No project assigned in the tracker",
                ctx.employee().name() + " (" + ctx.employee().movement().label() + ", started " + ctx.employee().startDate()
                        + ") has no project, so the exact role, KT owner and readiness expectations cannot be determined.",
                List.of(ctx.trackerId())));
    }
}
