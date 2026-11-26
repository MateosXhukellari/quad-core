package al.hackathon.onboarding.rules;

import static al.hackathon.onboarding.TestFixtures.context;
import static org.assertj.core.api.Assertions.assertThat;

import al.hackathon.onboarding.domain.Severity;
import org.junit.jupiter.api.Test;

class MissingProjectRuleTest {

    private final MissingProjectRule rule = new MissingProjectRule();

    @Test
    void flagsNoraAndLinaWhoHaveNoProject() {
        assertThat(rule.evaluate(context("ONB-003"))).singleElement().satisfies(f -> {
            assertThat(f.severity()).isEqualTo(Severity.HIGH);
            assertThat(f.evidenceIds()).containsExactly("TRK-ONB-003");
        });
        assertThat(rule.evaluate(context("ONB-009"))).hasSize(1);
    }

    @Test
    void ignoresCasesWithAProject() {
        assertThat(rule.evaluate(context("ONB-002"))).isEmpty();
    }
}
