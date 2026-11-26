package al.hackathon.onboarding.domain;

import java.time.Instant;
import java.util.List;

/** Full pipeline output for one employee. Immutable; cached by the orchestrator. */
public record CaseAnalysis(
        EmployeeCase employee,
        List<EvidenceItem> evidence,
        List<Fact> facts,
        List<Finding> findings,
        List<Conflict> conflicts,
        List<AccessRecord> access,
        List<ChecklistResult> checklist,
        ReadinessAssessment readiness,
        List<NextAction> actions,
        Severity risk,
        boolean stale,
        List<LlmTrace> traces,
        String aiMode,
        Instant analyzedAt) {

    public String caseId() {
        return employee.caseId();
    }

    public long checklistConfirmed() {
        return checklist.stream().filter(c -> c.status() == ChecklistStatus.CONFIRMED).count();
    }

    public boolean hasFinding(FindingType type) {
        return findings.stream().anyMatch(f -> f.type() == type);
    }

    public boolean hasMissingInfo() {
        return hasFinding(FindingType.MISSING_PROJECT) || hasFinding(FindingType.MISSING_MANAGER)
                || hasFinding(FindingType.NO_READINESS_DATE) || hasFinding(FindingType.UNANSWERED_REQUEST);
    }

    public boolean isBlocked() {
        return "Blocked".equalsIgnoreCase(employee.trackerStatus()) || hasFinding(FindingType.ACCESS_INCOMPLETE);
    }

    public EvidenceItem evidence(String evidenceId) {
        return evidence.stream().filter(e -> e.id().equals(evidenceId)).findFirst().orElse(null);
    }
}
