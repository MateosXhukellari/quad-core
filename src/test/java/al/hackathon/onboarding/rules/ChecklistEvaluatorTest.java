package al.hackathon.onboarding.rules;

import static al.hackathon.onboarding.TestFixtures.context;
import static org.assertj.core.api.Assertions.assertThat;

import al.hackathon.onboarding.domain.ChecklistResult;
import al.hackathon.onboarding.domain.ChecklistStatus;
import java.util.List;
import org.junit.jupiter.api.Test;

class ChecklistEvaluatorTest {

    private final ChecklistEvaluator evaluator = new ChecklistEvaluator();
    private final GapDetector gaps = RuleBasedGapDetector.withAllRules();

    private List<ChecklistResult> checklist(String caseId) {
        var ctx = context(caseId);
        return evaluator.evaluate(ctx, gaps.detect(ctx));
    }

    private ChecklistStatus status(String caseId, String item) {
        return checklist(caseId).stream().filter(c -> c.itemId().equals(item)).findFirst().orElseThrow().status();
    }

    @Test
    void alwaysScoresAllElevenItems() {
        assertThat(checklist("ONB-001")).hasSize(11);
    }

    @Test
    void scoresKeyItemsFromEvidence() {
        assertThat(status("ONB-003", "C02")).isEqualTo(ChecklistStatus.MISSING);
        assertThat(status("ONB-004", "C03")).isEqualTo(ChecklistStatus.MISSING);
        assertThat(status("ONB-002", "C04")).isEqualTo(ChecklistStatus.CONFIRMED);
        assertThat(status("ONB-002", "C05")).isEqualTo(ChecklistStatus.CONFIRMED);
        assertThat(status("ONB-005", "C07")).isEqualTo(ChecklistStatus.CONFIRMED);
        assertThat(status("ONB-005", "C09")).as("TL says Ready with Support, not final").isEqualTo(ChecklistStatus.MISSING);
        assertThat(status("ONB-006", "C10")).isEqualTo(ChecklistStatus.CONFIRMED);
        assertThat(status("ONB-008", "C11")).isEqualTo(ChecklistStatus.MISSING);
        assertThat(status("ONB-010", "C08")).isEqualTo(ChecklistStatus.MISSING);
    }

    @Test
    void selfReportNeverConfirmsAnItem() {
        assertThat(status("ONB-010", "C04")).isEqualTo(ChecklistStatus.UNKNOWN);
        assertThat(status("ONB-010", "C07")).isEqualTo(ChecklistStatus.UNKNOWN);
    }

    @Test
    void irisAccessIsNotTrackedSinceTheStaleNote() {
        assertThat(status("ONB-007", "C04")).isEqualTo(ChecklistStatus.UNKNOWN);
        assertThat(status("ONB-007", "C05")).isEqualTo(ChecklistStatus.MISSING);
    }
}
