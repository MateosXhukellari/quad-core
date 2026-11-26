package al.hackathon.onboarding.web;

import al.hackathon.onboarding.domain.CaseAnalysis;
import al.hackathon.onboarding.domain.CoordinatorDecision;
import al.hackathon.onboarding.domain.ReadinessLevel;
import java.time.LocalDate;

/**
 * One dashboard row for {@code GET /api/cases}: flat, display-ready (labels included), sorted by risk.
 *
 * @param trackerLevel readiness level implied by the tracker status; null when the status is not a level
 *                     ("On Track", "Blocked")
 * @param mismatch     the tracker status and the AI suggestion disagree (the dashboard flags these)
 * @param officialLevel level set by the coordinator's latest decision (#11); null until a human has decided
 * @param mock         a fictional test case from {@code data/mock/} (#54), not starter-pack data
 */
public record CaseSummary(
        String caseId,
        String employee,
        String movement,
        String project,
        String manager,
        String trackerStatus,
        LocalDate lastUpdate,
        String risk,
        boolean stale,
        boolean blocked,
        boolean missingInfo,
        String suggestedLevel,
        String suggestedLevelLabel,
        String confidence,
        int findings,
        int conflicts,
        int actions,
        long checklistConfirmed,
        int checklistTotal,
        String aiMode,
        LocalDate startDate,
        String trackerLevel,
        boolean mismatch,
        String officialLevel,
        boolean mock) {

    static CaseSummary of(CaseAnalysis a) {
        return of(a, null, false);
    }

    static CaseSummary of(CaseAnalysis a, CoordinatorDecision official) {
        return of(a, official, false);
    }

    static CaseSummary of(CaseAnalysis a, CoordinatorDecision official, boolean mock) {
        var e = a.employee();
        var r = a.readiness();
        ReadinessLevel tracker = ReadinessLevel.fromTrackerStatus(e.trackerStatus()).orElse(null);
        return new CaseSummary(a.caseId(), e.name(), e.movement().label(), e.project(), e.manager(), e.trackerStatus(),
                e.lastUpdate(), a.risk().name(), a.stale(), a.isBlocked(), a.hasMissingInfo(), r.suggestedLevel().name(),
                r.suggestedLevel().label(), r.confidence().name(), a.findings().size(), a.conflicts().size(),
                a.actions().size(), a.checklistConfirmed(), a.checklist().size(), a.aiMode(),
                e.startDate(), tracker == null ? null : tracker.name(), tracker != r.suggestedLevel(),
                official == null || official.decidedLevel() == null ? null : official.decidedLevel().name(), mock);
    }
}
