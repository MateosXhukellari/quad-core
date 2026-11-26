package al.hackathon.onboarding.rules;

import static al.hackathon.onboarding.TestFixtures.context;
import static org.assertj.core.api.Assertions.assertThat;

import al.hackathon.onboarding.TestFixtures;
import org.junit.jupiter.api.Test;

class MissingManagerRuleTest {

    private final MissingManagerRule rule = new MissingManagerRule();

    @Test
    void flagsAronWhoHasNoManager() {
        assertThat(rule.evaluate(context("ONB-004"))).singleElement()
                .satisfies(f -> assertThat(f.evidenceIds()).containsExactly("TRK-ONB-004"));
    }

    @Test
    void onlyAronIsMissingAManager() {
        TestFixtures.INGESTION.cases().stream().filter(c -> !c.caseId().equals("ONB-004"))
                .forEach(c -> assertThat(rule.evaluate(context(c.caseId()))).as(c.caseId()).isEmpty());
    }
}
