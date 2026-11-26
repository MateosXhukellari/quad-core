package al.hackathon.onboarding.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Builds one instance of every shared record (issue #2) and checks the invariants the contract promises. */
class ContractTest {

    static final LocalDate D = LocalDate.of(2026, 10, 14);

    @Test
    void everyRecordCanBeBuilt() {
        var employee = new EmployeeCase("ONB-002", "Leo Marin", LocalDate.of(2026, 10, 7), MovementType.REALLOCATION,
                "Nimbus", "Sara Neri", "Access Pending", D);
        var evidence = new EvidenceItem("EV-02", EvidenceType.EMAIL, D, SourceRole.ACCESS_SUPPORT, SourceRole.PROJECT_MANAGER,
                "ONB-002", null, "EV-01", "Email 2", "Nova VPN is active.");
        var fact = new Fact("EV-02", "ONB-002", FactType.ACCESS_STATE, "Nova VPN", "ACTIVE", SourceRole.ACCESS_SUPPORT, D,
                "Nova VPN is active.", Confidence.HIGH, FactOrigin.FIXTURE);
        var finding = new Finding("ONB-002-ACCESS_INCOMPLETE-NOVA_VPN", "ONB-002", FindingType.ACCESS_INCOMPLETE, "UNCONFIRMED_USE",
                Severity.MEDIUM, "Nova VPN: active, but usability not confirmed", "…", List.of("EV-02"));
        var claim = new Claim(ReadinessLevel.READY_WITH_SUPPORT, SourceRole.TECHNICAL_LEAD, 100, D, "EV-03", "…");
        var conflict = new Conflict("ONB-005-CONFLICT-READINESS", "ONB-005", "TECHNICAL_READINESS", "Technical readiness",
                ReadinessLevel.READY_WITH_SUPPORT, claim, List.of(), List.of(), "Authority", Severity.HIGH, false, "", null, null);
        var access = new AccessRecord("Nova VPN", LocalDate.of(2026, 10, 7), AccessState.PROVISIONED, AccessSignal.ACTIVE,
                AccessGap.UNCONFIRMED_USE, SourceRole.ACCESS_SUPPORT, D, "Nova VPN is active.", false, List.of("EV-01", "EV-02"));
        var checklist = new ChecklistResult("C05", "Access requests submitted and status tracked.", ChecklistStatus.CONFIRMED, "", List.of("EV-02"));
        var assessment = new ReadinessAssessment(ReadinessLevel.PRE_ONBOARDING, Confidence.MEDIUM, "basis", List.of(EvidenceRef.of(fact)),
                List.of(), List.of("Expected readiness date"), List.of("R3"), "rationale", FactOrigin.RULE);
        var action = new NextAction("ONB-002-A1", "ONB-002", "Leo Marin", "Chase Access Support", SourceRole.ACCESS_SUPPORT,
                "Access Support", null, LocalDate.of(2026, 10, 15), Severity.HIGH, List.of(finding.id()), "draft", FactOrigin.RULE);
        var trace = new LlmTrace(Instant.now(), "EvidenceExtractor", "claude-sonnet-5-5", "system-v1+extraction-v1", 900, 1200, 300, "OK", null);
        var analysis = new CaseAnalysis(employee, List.of(evidence), List.of(fact), List.of(finding), List.of(conflict), List.of(access),
                List.of(checklist), assessment, List.of(action), Severity.HIGH, false, List.of(trace), "OFFLINE", Instant.now());
        var decision = new CoordinatorDecision(1L, "ONB-002", DecisionType.ACCEPT, ReadinessLevel.PRE_ONBOARDING, "", "Coordinator",
                Instant.now(), ReadinessLevel.PRE_ONBOARDING, Confidence.MEDIUM, "snapshot", "Access Pending");
        var request = new DecisionRequest(DecisionType.OVERRIDE, ReadinessLevel.SHADOWING, "reason", "Coordinator");

        assertThat(analysis.caseId()).isEqualTo("ONB-002");
        assertThat(employee.trackerEvidenceId()).isEqualTo("TRK-ONB-002");
        assertThat(action.ownerDisplay()).isEqualTo("Access Support (owner name unknown)");
        assertThat(access.isComplete()).isFalse();
        assertThat(decision.agreesWithAi()).isTrue();
        assertThat(request.type()).isEqualTo(DecisionType.OVERRIDE);
        assertThat(finding.ownerKey()).isEqualTo("ACCESS_INCOMPLETE:UNCONFIRMED_USE");
    }

    @Test
    void findingWithoutCitationIsRejected() {
        assertThatThrownBy(() -> new Finding("x", "ONB-001", FindingType.NO_KT_EVIDENCE, null, Severity.LOW, "t", "d", List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void readinessLevelsAreOrderedAndCapsWork() {
        assertThat(ReadinessLevel.FINAL_READY.cappedAt(ReadinessLevel.SUPPORTED_EXECUTION)).isEqualTo(ReadinessLevel.SUPPORTED_EXECUTION);
        assertThat(ReadinessLevel.SHADOWING.cappedAt(ReadinessLevel.SUPPORTED_EXECUTION)).isEqualTo(ReadinessLevel.SHADOWING);
        assertThat(ReadinessLevel.CANNOT_ASSESS.cappedAt(ReadinessLevel.SHADOWING)).isEqualTo(ReadinessLevel.CANNOT_ASSESS);
        assertThat(ReadinessLevel.fromTrackerStatus("On Track")).isEmpty();
        assertThat(ReadinessLevel.fromTrackerStatus("KT Started")).contains(ReadinessLevel.SHADOWING);
    }

    @Test
    void activeAccessIsNotUsable() {
        assertThat(AccessSignal.ACTIVE.reached()).isEqualTo(AccessState.PROVISIONED);
        assertThat(AccessSignal.parse("awaiting approval")).contains(AccessSignal.AWAITING_APPROVAL);
        assertThat(SourceRole.parse("Technical Lead")).isEqualTo(SourceRole.TECHNICAL_LEAD);
    }
}
