package al.hackathon.onboarding.rules;

import static al.hackathon.onboarding.TestFixtures.context;
import static org.assertj.core.api.Assertions.assertThat;

import al.hackathon.onboarding.TestFixtures;
import al.hackathon.onboarding.config.AppProperties;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class UnansweredRequestRuleTest {

    private final UnansweredRequestRule rule = new UnansweredRequestRule();

    @Test
    void linasRequestToTechnicalManagerIsUnansweredFor4BusinessDays() {
        assertThat(rule.evaluate(context("ONB-009"))).singleElement().satisfies(f -> {
            assertThat(f.evidenceIds()).containsExactly("EV-05");
            assertThat(f.qualifier()).isEqualTo("TECHNICAL_MANAGER");
            assertThat(f.title()).contains("4 business days");
        });
    }

    @Test
    void leosRequestWasAnsweredByAccessSupport() {
        assertThat(rule.evaluate(context("ONB-002"))).isEmpty();
    }

    @Test
    void notFlaggedWithinThreeBusinessDays() {
        var base = context("ONB-009");
        var early = new CaseContext(base.employee(), base.evidence(), base.facts(), base.access(),
                new AppProperties(LocalDate.of(2026, 10, 13), 7, 3, TestFixtures.PROPS.ai()), base.config());
        assertThat(rule.evaluate(early)).isEmpty();
    }

    @Test
    void businessDaysSkipWeekends() {
        assertThat(BusinessDays.between(LocalDate.of(2026, 10, 8), LocalDate.of(2026, 10, 14))).isEqualTo(4);
        assertThat(BusinessDays.plus(LocalDate.of(2026, 10, 16), 1)).isEqualTo(LocalDate.of(2026, 10, 19));
    }
}
