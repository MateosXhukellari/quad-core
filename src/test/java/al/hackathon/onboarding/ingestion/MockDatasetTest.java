package al.hackathon.onboarding.ingestion;

import org.springframework.security.test.context.support.WithMockUser;
import static org.assertj.core.api.Assertions.assertThat;

import al.hackathon.onboarding.domain.CaseAnalysis;
import al.hackathon.onboarding.domain.Finding;
import al.hackathon.onboarding.domain.FindingType;
import al.hackathon.onboarding.domain.ReadinessLevel;
import al.hackathon.onboarding.pipeline.OnboardingPipeline;
import al.hackathon.onboarding.web.CaseController;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * Issue #54: the fictional test cases in data/mock (ONB-011..ONB-020). Each one exercises a specific path of the rules;
 * the 10 starter-pack cases are untouched and nothing changes when the mock data is off.
 */
class MockDatasetTest {

    @Test
    void offByDefaultTheStarterPackIsAllThereIs() {
        var agent = new FileIngestionAgent();
        assertThat(agent.cases()).hasSize(10);
        assertThat(agent.mockCaseIds()).isEmpty();
        assertThat(agent.findCase("ONB-011")).isEmpty();
    }

    @Test
    void mockDataLoadsCleanlyNextToTheStarterPack() {
        var agent = new FileIngestionAgent(true);
        assertThat(agent.cases()).hasSize(20);
        assertThat(agent.mockCaseIds()).hasSize(10).allMatch(id -> id.compareTo("ONB-011") >= 0 && id.compareTo("ONB-020") <= 0);
        assertThat(agent.validationProblems()).isEmpty();
        // Starter-pack rows are loaded exactly as before
        assertThat(agent.findCase("ONB-002")).get().satisfies(c -> assertThat(c.trackerStatus()).isEqualTo("Access Pending"));
        assertThat(agent.evidenceFor("ONB-011")).extracting(e -> e.id()).contains("TRK-ONB-011", "EV-M01", "EV-M02");
    }

    @Nested
    @SpringBootTest(properties = "app.data.include-mock=true")
    @WithMockUser(username = "coordinator", roles = "PMO_COORDINATOR") // #24: the case list needs a login
    @ActiveProfiles("test")
    class Pipeline {

        @Autowired
        OnboardingPipeline pipeline;
        @Autowired
        CaseController cases;

        private CaseAnalysis a(String id) {
            return pipeline.analysis(id);
        }

        private List<FindingType> gaps(String id) {
            return a(id).findings().stream().map(Finding::type).toList();
        }

        @Test
        void dashboardListsAndFlagsTheMockCases() {
            var rows = cases.cases();
            assertThat(rows).hasSize(20);
            assertThat(rows.stream().filter(r -> r.mock()).map(r -> r.caseId()))
                    .containsExactlyInAnyOrder("ONB-011", "ONB-012", "ONB-013", "ONB-014", "ONB-015",
                            "ONB-016", "ONB-017", "ONB-018", "ONB-019", "ONB-020");
            assertThat(rows.stream().filter(r -> r.caseId().equals("ONB-002")).findFirst()).get()
                    .satisfies(r -> assertThat(r.mock()).isFalse());
        }

        @Test
        void ada_technicalLeadValidatedFinalReady() {
            var ada = a("ONB-011");
            assertThat(ada.readiness().suggestedLevel()).isEqualTo(ReadinessLevel.FINAL_READY);
            assertThat(ada.findings()).isEmpty();
        }

        @Test
        void ben_blockedWithAnExplainedBlockerIsNotFlaggedAsUnverified() {
            assertThat(gaps("ONB-012")).doesNotContain(FindingType.UNVERIFIED_STATUS).contains(FindingType.NO_KT_EVIDENCE);
        }

        @Test
        void cara_staleOnTrackWithNoEvidence() {
            assertThat(gaps("ONB-013")).contains(FindingType.STALE_STATUS, FindingType.UNVERIFIED_STATUS, FindingType.NO_KT_EVIDENCE);
            assertThat(a("ONB-013").readiness().suggestedLevel()).isEqualTo(ReadinessLevel.CANNOT_ASSESS);
        }

        @Test
        void dev_missingManagerAndAnUnansweredRequest() {
            assertThat(gaps("ONB-014")).contains(FindingType.MISSING_MANAGER, FindingType.UNANSWERED_REQUEST, FindingType.NO_KT_EVIDENCE);
        }

        @Test
        void elin_missingProjectCannotBeAssessed() {
            assertThat(gaps("ONB-015")).contains(FindingType.MISSING_PROJECT);
            assertThat(a("ONB-015").readiness().suggestedLevel()).isEqualTo(ReadinessLevel.CANNOT_ASSESS);
        }

        @Test
        void finn_equalAuthoritySameDayDisagreementGoesToAHuman() {
            var finn = a("ONB-016");
            assertThat(finn.conflicts()).hasSize(1);
            assertThat(finn.readiness().rulesApplied()).anyMatch(r -> r.contains("Unresolved conflict"));
        }

        @Test
        void hugo_shadowingWithoutAReadinessDate() {
            assertThat(gaps("ONB-018")).containsExactly(FindingType.NO_READINESS_DATE);
            assertThat(a("ONB-018").readiness().suggestedLevel()).isEqualTo(ReadinessLevel.SHADOWING);
        }

        @Test
        void ines_staleSelfReportedPartiallyReady() {
            assertThat(gaps("ONB-019")).contains(FindingType.STALE_STATUS);
            assertThat(a("ONB-019").readiness().suggestedLevel()).isEqualTo(ReadinessLevel.PARTIALLY_READY);
        }

        @Test
        void jae_freshlyRequestedAccessIsIncompleteButNotYetUnanswered() {
            assertThat(gaps("ONB-020")).contains(FindingType.ACCESS_INCOMPLETE).doesNotContain(FindingType.UNANSWERED_REQUEST);
        }
    }
}
