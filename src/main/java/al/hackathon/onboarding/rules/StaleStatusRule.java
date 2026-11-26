package al.hackathon.onboarding.rules;

import al.hackathon.onboarding.domain.Finding;
import al.hackathon.onboarding.domain.FindingType;
import al.hackathon.onboarding.domain.Severity;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Tracker row last updated more than {@code app.stale-days} (default 7) calendar days before the reference date.
 * MEDIUM, escalated to HIGH when the stale status is positive ("On Track", "Ready…"): a reassuring status nobody
 * has checked is the most dangerous kind.
 */
@Component
public final class StaleStatusRule implements GapRule {

    static final Set<String> POSITIVE = Set.of("on track", "ready with support", "ready", "partially ready");

    @Override
    public FindingType type() {
        return FindingType.STALE_STATUS;
    }

    @Override
    public List<Finding> evaluate(CaseContext ctx) {
        if (ctx.employee().lastUpdate() == null) {
            return List.of(new Finding(findingId(ctx, null), ctx.caseId(), type(), "NO_DATE", Severity.HIGH,
                    "Tracker row has no valid last-update date",
                    "The freshness of \"" + ctx.employee().trackerStatus() + "\" cannot be checked.", List.of(ctx.trackerId())));
        }
        long age = ChronoUnit.DAYS.between(ctx.employee().lastUpdate(), ctx.referenceDate());
        if (age <= ctx.props().staleDays()) {
            return List.of();
        }
        boolean positive = isPositive(ctx.employee().trackerStatus());
        List<String> cites = new ArrayList<>();
        cites.add(ctx.trackerId());
        ctx.evidence().stream()
                .filter(e -> e.type() == al.hackathon.onboarding.domain.EvidenceType.TRACKER_NOTE)
                .forEach(e -> cites.add(e.id()));
        return List.of(new Finding(findingId(ctx, null), ctx.caseId(), type(), null,
                positive ? Severity.HIGH : Severity.MEDIUM,
                "Tracker status \"" + ctx.employee().trackerStatus() + "\" is " + age + " days old",
                "Last update " + ctx.employee().lastUpdate() + " vs. as-of date " + ctx.referenceDate()
                        + " (threshold " + ctx.props().staleDays() + " days)."
                        + (positive ? " A positive status that nobody has re-confirmed cannot be relied on." : ""),
                cites));
    }

    static boolean isPositive(String status) {
        return status != null && POSITIVE.contains(status.toLowerCase(Locale.ROOT));
    }
}
