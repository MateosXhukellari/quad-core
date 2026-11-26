package al.hackathon.onboarding.domain;

import java.time.LocalDate;
import java.util.List;

/**
 * Latest known state of one system for one employee, built from ACCESS_STATE facts.
 *
 * @param reached         highest life-cycle state confirmed by evidence
 * @param selfReportedOnly true when the only evidence is the employee's own statement (lowest authority)
 */
public record AccessRecord(
        String system,
        LocalDate requestedOn,
        AccessState reached,
        AccessSignal latestSignal,
        AccessGap gap,
        SourceRole latestSource,
        LocalDate latestDate,
        String latestQuote,
        boolean selfReportedOnly,
        List<String> evidenceIds) {

    public boolean has(AccessState state) {
        return reached.ordinal() >= state.ordinal();
    }

    public boolean isComplete() {
        return reached == AccessState.USABLE && !selfReportedOnly;
    }
}
