package al.hackathon.onboarding.rules;

import al.hackathon.onboarding.domain.Finding;
import al.hackathon.onboarding.domain.FindingType;
import al.hackathon.onboarding.domain.Severity;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * The tracker implies KT is under way (anything except Pre-Onboarding / Access Pending) for an employee who has
 * started, but no evidence outside the tracker row describes KT activity or readiness. MEDIUM.
 */
@Component
public final class NoKtEvidenceRule implements GapRule {

    static final Set<String> PRE_KT_STATUSES = Set.of("pre-onboarding", "pre onboarding", "access pending", "not started");

    @Override
    public FindingType type() {
        return FindingType.NO_KT_EVIDENCE;
    }

    @Override
    public List<Finding> evaluate(CaseContext ctx) {
        String status = ctx.employee().trackerStatus();
        boolean ktImplied = status != null && !PRE_KT_STATUSES.contains(status.toLowerCase(Locale.ROOT));
        boolean started = ctx.employee().startDate() != null && !ctx.employee().startDate().isAfter(ctx.referenceDate());
        if (!ktImplied || !started || !ctx.evidencedReadinessClaims().isEmpty()) {
            return List.of();
        }
        return List.of(new Finding(findingId(ctx, null), ctx.caseId(), type(), null, Severity.MEDIUM,
                "No KT evidence behind \"" + status + "\"",
                "No KT plan, shadowing log or Technical Lead / KT owner update exists for " + ctx.employee().name()
                        + "; the tracker status is the only source.",
                List.of(ctx.trackerId())));
    }
}
