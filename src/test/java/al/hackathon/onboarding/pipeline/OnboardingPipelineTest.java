package al.hackathon.onboarding.pipeline;

import static org.assertj.core.api.Assertions.assertThat;

import al.hackathon.onboarding.domain.CaseAnalysis;
import al.hackathon.onboarding.domain.Severity;
import al.hackathon.onboarding.review.AuditRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/** Issue #10 — all 10 cases run offline through agents 1→6, cached, sorted by risk. */
@SpringBootTest
@ActiveProfiles("test")
class OnboardingPipelineTest {

    @Autowired
    OnboardingPipeline pipeline;
    @Autowired
    AuditRepository audit;

    @Test
    void analysesAllTenCasesOfflineSortedByRisk() {
        List<CaseAnalysis> all = pipeline.analyzeAll();
        assertThat(all).hasSize(10);
        assertThat(all).allSatisfy(a -> {
            assertThat(a.aiMode()).isEqualTo("OFFLINE");
            assertThat(a.checklist()).hasSize(11);
            assertThat(a.readiness()).isNotNull();
            assertThat(a.traces()).isNotEmpty();
        });
        assertThat(all.getFirst().risk()).isEqualTo(Severity.HIGH);
        assertThat(all.getLast().caseId()).isEqualTo("ONB-006");
    }

    @Test
    void resultsAreCachedAndReanalyseRefreshesAndAudits() {
        var first = pipeline.analysis("ONB-002");
        assertThat(pipeline.analysis("ONB-002")).isSameAs(first);
        var again = pipeline.reanalyze("ONB-002", "test");
        assertThat(again).isNotSameAs(first);
        assertThat(again.findings()).hasSameSizeAs(first.findings());
        assertThat(audit.findByCaseIdOrderByAtDescIdDesc("ONB-002")).anyMatch(e -> e.getEventType().equals("REANALYZED"));
    }
}
