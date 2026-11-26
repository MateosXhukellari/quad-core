package al.hackathon.onboarding.rules;

import al.hackathon.onboarding.config.AppProperties;
import al.hackathon.onboarding.config.OnboardingConfig;
import al.hackathon.onboarding.domain.AccessRecord;
import al.hackathon.onboarding.domain.EmployeeCase;
import al.hackathon.onboarding.domain.EvidenceItem;
import al.hackathon.onboarding.domain.Fact;
import al.hackathon.onboarding.domain.FactType;
import al.hackathon.onboarding.domain.SourceRole;
import java.time.LocalDate;
import java.util.List;

/** Everything the deterministic agents need about one employee. Immutable. */
public record CaseContext(
        EmployeeCase employee,
        List<EvidenceItem> evidence,
        List<Fact> facts,
        List<AccessRecord> access,
        AppProperties props,
        OnboardingConfig config) {

    public static CaseContext of(EmployeeCase employee, List<EvidenceItem> evidence, List<Fact> facts,
                                 AppProperties props, OnboardingConfig config) {
        return new CaseContext(employee, List.copyOf(evidence), List.copyOf(facts),
                AccessLedger.build(facts, config), props, config);
    }

    public LocalDate referenceDate() {
        return props.referenceDate();
    }

    public String caseId() {
        return employee.caseId();
    }

    public String trackerId() {
        return employee.trackerEvidenceId();
    }

    public List<Fact> facts(FactType type) {
        return facts.stream().filter(f -> f.factType() == type).toList();
    }

    /** Readiness claims that come from real evidence (not the tracker row itself). */
    public List<Fact> evidencedReadinessClaims() {
        return facts(FactType.READINESS_CLAIM).stream()
                .filter(f -> !f.evidenceId().equals(trackerId()))
                .toList();
    }

    /** Any fact from a source other than the PMO tracker (i.e. independent of the tracker). */
    public boolean hasNonTrackerEvidence() {
        return facts.stream().anyMatch(f -> f.sourceRole() != SourceRole.PMO_TRACKER);
    }

    public EvidenceItem evidenceById(String id) {
        return evidence.stream().filter(e -> e.id().equals(id)).findFirst().orElse(null);
    }

    public CaseContext withFacts(List<Fact> newFacts) {
        return of(employee, evidence, newFacts, props, config);
    }
}
