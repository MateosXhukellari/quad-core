package al.hackathon.onboarding.rules;

import static al.hackathon.onboarding.TestFixtures.context;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class NoReadinessDateRuleTest {

    private final NoReadinessDateRule rule = new NoReadinessDateRule();

    @Test
    void owenHasNoFinalReadinessReviewDate() {
        assertThat(rule.evaluate(context("ONB-010"))).singleElement()
                .satisfies(f -> assertThat(f.evidenceIds()).containsExactly("EV-06"));
    }

    @Test
    void notRaisedWithoutExplicitEvidence() {
        assertThat(rule.evaluate(context("ONB-005"))).isEmpty();
        assertThat(rule.evaluate(context("ONB-009"))).as("Lina's request is an UNANSWERED_REQUEST, not this rule").isEmpty();
    }
}
