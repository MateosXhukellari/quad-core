package al.hackathon.onboarding.rules;

import al.hackathon.onboarding.domain.FactType;
import al.hackathon.onboarding.domain.Finding;
import al.hackathon.onboarding.domain.FindingType;
import al.hackathon.onboarding.domain.Severity;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * Tracker says "Blocked" with no stated blocker (HIGH: nobody can act on it), or "On Track" with no evidence from
 * any source other than the tracker itself (MEDIUM).
 */
@Component
public final class UnverifiedStatusRule implements GapRule {

    @Override
    public FindingType type() {
        return FindingType.UNVERIFIED_STATUS;
    }

    @Override
    public List<Finding> evaluate(CaseContext ctx) {
        String status = ctx.employee().trackerStatus() == null ? "" : ctx.employee().trackerStatus().toLowerCase(Locale.ROOT);
        return switch (status) {
            case "blocked" -> ctx.facts(FactType.BLOCKER).isEmpty()
                    ? List.of(new Finding(findingId(ctx, null), ctx.caseId(), type(), "BLOCKED", Severity.HIGH,
                            "\"Blocked\" with no blocker reason or owner",
                            "The tracker marks " + ctx.employee().name() + " as Blocked, but no evidence states what the blocker is, "
                                    + "who owns it or when it will be resolved.",
                            List.of(ctx.trackerId())))
                    : List.of();
            case "on track" -> ctx.hasNonTrackerEvidence()
                    ? List.of()
                    : List.of(new Finding(findingId(ctx, null), ctx.caseId(), type(), "ON_TRACK", Severity.MEDIUM,
                            "\"On Track\" is not supported by any evidence",
                            "Only the tracker itself says " + ctx.employee().name() + " is On Track; no Technical Lead, KT owner, "
                                    + "manager or access evidence confirms it.",
                            List.of(ctx.trackerId())));
            default -> List.of();
        };
    }
}
