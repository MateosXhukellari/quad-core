package al.hackathon.onboarding.rules;

import static al.hackathon.onboarding.TestFixtures.context;
import static org.assertj.core.api.Assertions.assertThat;

import al.hackathon.onboarding.TestFixtures;
import al.hackathon.onboarding.domain.Severity;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class StaleStatusRuleTest {

    private final StaleStatusRule rule = new StaleStatusRule();

    @Test
    void irisOnTrackSince20SepIsStaleAndHigh() {
        assertThat(rule.evaluate(context("ONB-007"))).singleElement().satisfies(f -> {
            assertThat(f.severity()).isEqualTo(Severity.HIGH);
            assertThat(f.evidenceIds()).contains("TRK-ONB-007", "EV-07");
            assertThat(f.title()).contains("24 days");
        });
    }

    @Test
    void noraOnTrackSince30SepIsStaleAndHigh() {
        assertThat(rule.evaluate(context("ONB-003"))).singleElement()
                .satisfies(f -> assertThat(f.severity()).isEqualTo(Severity.HIGH));
    }

    @Test
    void nonPositiveStaleStatusIsOnlyMedium() {
        var ctx = context("ONB-004", e -> TestFixtures.withLastUpdate(e, LocalDate.of(2026, 9, 30)));
        assertThat(rule.evaluate(ctx)).singleElement().satisfies(f -> assertThat(f.severity()).isEqualTo(Severity.MEDIUM));
    }

    @Test
    void sevenDaysIsNotStaleYet() {
        assertThat(rule.evaluate(context("ONB-001", e -> TestFixtures.withLastUpdate(e, LocalDate.of(2026, 10, 7))))).isEmpty();
        assertThat(rule.evaluate(context("ONB-009"))).as("Lina, 09-Oct = 5 days").isEmpty();
    }
}
