package al.hackathon.onboarding.rules;

import al.hackathon.onboarding.domain.AccessGap;
import al.hackathon.onboarding.domain.AccessRecord;
import al.hackathon.onboarding.domain.AccessState;
import al.hackathon.onboarding.domain.Finding;
import al.hackathon.onboarding.domain.FindingType;
import al.hackathon.onboarding.domain.Severity;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * One finding per system that is not yet USABLE (Starter Pack §7: "An account should not be marked complete
 * until the user can successfully use it"). Pending approval / not provisioned / unknown = HIGH;
 * provisioned-but-unconfirmed = MEDIUM. An employee's own "all tools available" is not contradicted here
 * (nothing to contradict it) but is never counted as confirmed either.
 */
@Component
public final class AccessIncompleteRule implements GapRule {

    @Override
    public FindingType type() {
        return FindingType.ACCESS_INCOMPLETE;
    }

    @Override
    public List<Finding> evaluate(CaseContext ctx) {
        List<Finding> out = new ArrayList<>();
        for (AccessRecord r : ctx.access()) {
            if (r.isComplete() || (r.selfReportedOnly() && r.reached() == AccessState.USABLE)) {
                continue;
            }
            Severity severity = r.gap() == AccessGap.UNCONFIRMED_USE ? Severity.MEDIUM : Severity.HIGH;
            String requested = r.requestedOn() == null ? "request date unknown" : "requested " + r.requestedOn();
            out.add(new Finding(findingId(ctx, r.system()), ctx.caseId(), type(), r.gap().name(), severity,
                    r.system() + ": " + describe(r.gap()),
                    requested + "; latest status " + r.latestDate() + " from " + r.latestSource().label()
                            + ": \"" + r.latestQuote() + "\". Highest confirmed state: " + r.reached() + " (complete = USABLE).",
                    r.evidenceIds()));
        }
        return out;
    }

    /** The access record a finding of this rule was raised for. Single owner of the finding-id scheme (#33). */
    public Optional<AccessRecord> recordFor(CaseContext ctx, Finding finding) {
        return ctx.access().stream().filter(r -> findingId(ctx, r.system()).equals(finding.id())).findFirst();
    }

    static String describe(AccessGap gap) {
        return switch (gap) {
            case AWAITING_APPROVAL -> "awaiting application-owner approval";
            case NOT_PROVISIONED -> "not provisioned";
            case UNCONFIRMED_USE -> "active, but usability not confirmed";
            case UNKNOWN -> "status unknown / still pending";
            case NONE -> "usable";
        };
    }
}
