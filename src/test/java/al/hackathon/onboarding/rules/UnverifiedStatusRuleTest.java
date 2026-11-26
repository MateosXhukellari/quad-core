package al.hackathon.onboarding.rules;

import static al.hackathon.onboarding.TestFixtures.context;
import static org.assertj.core.api.Assertions.assertThat;

import al.hackathon.onboarding.TestFixtures;
import al.hackathon.onboarding.domain.Severity;
import org.junit.jupiter.api.Test;

class UnverifiedStatusRuleTest {

    private final UnverifiedStatusRule rule = new UnverifiedStatusRule();

    @Test
    void theoBlockedWithoutReasonIsHigh() {
        assertThat(rule.evaluate(context("ONB-008"))).singleElement().satisfies(f -> {
            assertThat(f.qualifier()).isEqualTo("BLOCKED");
            assertThat(f.severity()).isEqualTo(Severity.HIGH);
        });
    }

    @Test
    void onTrackWithOnlyTrackerEvidenceIsUnverified() {
        assertThat(rule.evaluate(context("ONB-003"))).singleElement().satisfies(f -> assertThat(f.qualifier()).isEqualTo("ON_TRACK"));
        assertThat(rule.evaluate(context("ONB-007"))).as("Iris: only the tracker note").hasSize(1);
    }

    @Test
    void onTrackBackedByIndependentEvidenceIsFine() {
        assertThat(rule.evaluate(context("ONB-005", e -> TestFixtures.withStatus(e, "On Track")))).isEmpty();
    }
}
