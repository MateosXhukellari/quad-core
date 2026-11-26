package al.hackathon.onboarding.rules;

import al.hackathon.onboarding.domain.Finding;
import al.hackathon.onboarding.domain.FindingType;
import al.hackathon.onboarding.domain.Severity;
import java.util.List;
import org.springframework.stereotype.Component;

/** No manager in the tracker: nobody owns practical blockers. Always HIGH. */
@Component
public final class MissingManagerRule implements GapRule {

    @Override
    public FindingType type() {
        return FindingType.MISSING_MANAGER;
    }

    @Override
    public List<Finding> evaluate(CaseContext ctx) {
        if (ctx.employee().manager() != null) {
            return List.of();
        }
        return List.of(new Finding(findingId(ctx, null), ctx.caseId(), type(), null, Severity.HIGH,
                "No manager recorded in the tracker",
                ctx.employee().name() + " has no Line Manager on record, so practical blockers have no owner and local progress is not followed.",
                List.of(ctx.trackerId())));
    }
}
