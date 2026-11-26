package al.hackathon.onboarding.rules;

import static al.hackathon.onboarding.TestFixtures.context;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class NoKtEvidenceRuleTest {

    private final NoKtEvidenceRule rule = new NoKtEvidenceRule();

    @ParameterizedTest
    @ValueSource(strings = {"ONB-001", "ONB-003", "ONB-004", "ONB-008", "ONB-009"})
    void flagsTrackerStatusesWithNoKtEvidence(String caseId) {
        assertThat(rule.evaluate(context(caseId))).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ONB-002", "ONB-005", "ONB-006", "ONB-007", "ONB-010"})
    void notRaisedBeforeKtOrWhenEvidenceExists(String caseId) {
        assertThat(rule.evaluate(context(caseId))).isEmpty();
    }

    @Test
    void citesTheTrackerRow() {
        assertThat(rule.evaluate(context("ONB-001")).getFirst().evidenceIds()).containsExactly("TRK-ONB-001");
    }
}
