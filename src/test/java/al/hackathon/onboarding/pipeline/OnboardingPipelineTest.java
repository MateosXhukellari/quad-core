package al.hackathon.onboarding.pipeline;

import static al.hackathon.onboarding.domain.FindingType.ACCESS_INCOMPLETE;
import static al.hackathon.onboarding.domain.FindingType.MISSING_MANAGER;
import static al.hackathon.onboarding.domain.FindingType.MISSING_PROJECT;
import static al.hackathon.onboarding.domain.FindingType.NO_KT_EVIDENCE;
import static al.hackathon.onboarding.domain.FindingType.NO_READINESS_DATE;
import static al.hackathon.onboarding.domain.FindingType.STALE_STATUS;
import static al.hackathon.onboarding.domain.FindingType.UNANSWERED_REQUEST;
import static al.hackathon.onboarding.domain.FindingType.UNVERIFIED_STATUS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import al.hackathon.onboarding.domain.CaseAnalysis;
import al.hackathon.onboarding.domain.Confidence;
import al.hackathon.onboarding.domain.Finding;
import al.hackathon.onboarding.domain.FindingType;
import al.hackathon.onboarding.domain.ReadinessLevel;
import al.hackathon.onboarding.domain.Severity;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * Issue #10 — runs the real Spring pipeline offline (fixtures, no API key) for all 10 cases and compares each with
 * the expected answer (the golden oracle, also SPEC.md → Evaluation).
 */
@SpringBootTest
@ActiveProfiles("test")
class OnboardingPipelineTest {

    @Autowired
    OnboardingPipeline pipeline;

    record Expected(String caseId, List<FindingType> findings, int conflicts, ReadinessLevel level, Confidence confidence, Severity risk) {
    }

    static Stream<Arguments> oracle() {
        return Stream.of(
                new Expected("ONB-001", List.of(NO_KT_EVIDENCE), 0, ReadinessLevel.SHADOWING, Confidence.LOW, Severity.MEDIUM),
                new Expected("ONB-002", List.of(ACCESS_INCOMPLETE, ACCESS_INCOMPLETE, ACCESS_INCOMPLETE), 0, ReadinessLevel.PRE_ONBOARDING, Confidence.MEDIUM, Severity.HIGH),
                new Expected("ONB-003", List.of(MISSING_PROJECT, STALE_STATUS, UNVERIFIED_STATUS, NO_KT_EVIDENCE), 0, ReadinessLevel.CANNOT_ASSESS, Confidence.LOW, Severity.HIGH),
                new Expected("ONB-004", List.of(MISSING_MANAGER, NO_KT_EVIDENCE), 0, ReadinessLevel.SHADOWING, Confidence.LOW, Severity.HIGH),
                new Expected("ONB-005", List.of(), 1, ReadinessLevel.READY_WITH_SUPPORT, Confidence.HIGH, Severity.HIGH),
                new Expected("ONB-006", List.of(), 0, ReadinessLevel.PRE_ONBOARDING, Confidence.MEDIUM, Severity.LOW),
                new Expected("ONB-007", List.of(STALE_STATUS, ACCESS_INCOMPLETE, UNVERIFIED_STATUS), 0, ReadinessLevel.SHADOWING, Confidence.LOW, Severity.HIGH),
                new Expected("ONB-008", List.of(UNVERIFIED_STATUS, NO_KT_EVIDENCE), 0, ReadinessLevel.CANNOT_ASSESS, Confidence.LOW, Severity.HIGH),
                new Expected("ONB-009", List.of(MISSING_PROJECT, UNANSWERED_REQUEST, NO_KT_EVIDENCE), 0, ReadinessLevel.CANNOT_ASSESS, Confidence.LOW, Severity.HIGH),
                new Expected("ONB-010", List.of(NO_READINESS_DATE), 1, ReadinessLevel.PARTIALLY_READY, Confidence.MEDIUM, Severity.MEDIUM)
        ).map(Arguments::of);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("oracle")
    void matchesOracle(Expected e) {
        CaseAnalysis a = pipeline.analysis(e.caseId());
        assertThat(a.findings()).extracting(Finding::type).containsExactlyInAnyOrderElementsOf(e.findings());
        assertThat(a.conflicts()).hasSize(e.conflicts());
        assertThat(a.readiness().suggestedLevel()).isEqualTo(e.level());
        assertThat(a.readiness().confidence()).isEqualTo(e.confidence());
        assertThat(a.risk()).isEqualTo(e.risk());
        assertThat(a.aiMode()).isEqualTo("OFFLINE");
        assertThat(a.findings()).allSatisfy(f -> assertThat(f.evidenceIds()).isNotEmpty());
        assertThat(a.actions()).allSatisfy(x -> {
            assertThat(x.linkedFindingIds()).isNotEmpty();
            assertThat(x.draftMessage()).contains(a.employee().firstName());
        });
    }

    @Test
    void evaConflictTechnicalLeadWins() {
        var c = pipeline.analysis("ONB-005").conflicts().getFirst();
        assertThat(c.resolvedLevel()).isEqualTo(ReadinessLevel.READY_WITH_SUPPORT);
        assertThat(c.winning().evidenceId()).isEqualTo("EV-03");
        assertThat(c.rejected()).extracting(r -> r.evidenceId()).containsExactly("EV-04");
        assertThat(c.severity()).isEqualTo(Severity.HIGH);
        assertThat(c.explanation()).contains("[EV-03]");
    }

    @Test
    void owenSelfReportHasLowestWeight() {
        var c = pipeline.analysis("ONB-010").conflicts().getFirst();
        assertThat(c.resolvedLevel()).isEqualTo(ReadinessLevel.PARTIALLY_READY);
        assertThat(c.severity()).isEqualTo(Severity.MEDIUM);
        assertThat(c.note()).contains("Candidate for Ready with Support");
    }

    @Test
    void leoOrionActionIsOwnedByAccessSupportDueNextBusinessDay() {
        var orion = pipeline.analysis("ONB-002").actions().stream()
                .filter(x -> x.action().contains("Orion Portal")).findFirst().orElseThrow();
        assertThat(orion.action()).startsWith("Chase Access Support for Leo's Orion Portal application-owner approval");
        assertThat(orion.ownerLabel()).isEqualTo("Access Support");
        assertThat(orion.ownerNameUnknown()).isTrue();
        assertThat(orion.dueDate()).hasToString("2026-10-15");
        assertThat(orion.priority()).isEqualTo(Severity.HIGH);
    }

    @Test
    void noahOnlyKeepsTheAtlasFolderReference() {
        var a = pipeline.analysis("ONB-006");
        assertThat(a.checklist()).filteredOn(c -> c.itemId().equals("C10")).singleElement()
                .satisfies(c -> assertThat(c.note()).contains("/Team/Operations/Onboarding"));
    }

    @Test
    void analyzeAllCoversTenCasesHighestRiskFirstAndReanalyzeReplacesTheCache() {
        List<CaseAnalysis> all = pipeline.analyzeAll();
        assertThat(all).hasSize(10);
        assertThat(all.getFirst().risk()).isEqualTo(Severity.HIGH);
        assertThat(all.getLast().caseId()).isEqualTo("ONB-006");
        CaseAnalysis before = pipeline.analysis("ONB-002");
        assertThat(pipeline.analysis("ONB-002")).isSameAs(before);
        assertThat(pipeline.reanalyze("ONB-002")).isNotSameAs(before);
        assertThatThrownBy(() -> pipeline.analysis("ONB-999")).isInstanceOf(java.util.NoSuchElementException.class);
    }

    @Test
    void ownerNamesComeOnlyFromTheDataset() {
        pipeline.analyzeAll().forEach(a -> a.actions().forEach(x -> {
            if (x.ownerName() != null) {
                assertThat(x.ownerName()).isEqualTo(a.employee().manager());
            }
        }));
    }
}
