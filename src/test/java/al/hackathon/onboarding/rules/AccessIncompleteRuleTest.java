package al.hackathon.onboarding.rules;

import static al.hackathon.onboarding.TestFixtures.context;
import static org.assertj.core.api.Assertions.assertThat;

import al.hackathon.onboarding.domain.AccessGap;
import al.hackathon.onboarding.domain.AccessState;
import al.hackathon.onboarding.domain.Finding;
import al.hackathon.onboarding.domain.Severity;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class AccessIncompleteRuleTest {

    private final AccessIncompleteRule rule = new AccessIncompleteRule();

    @Test
    void leoHasThreeSystemsThatAreNotUsable() {
        var ctx = context("ONB-002");
        assertThat(ctx.access()).hasSize(3);
        assertThat(ctx.access()).allSatisfy(r -> assertThat(r.requestedOn()).isEqualTo(LocalDate.of(2026, 10, 7)));

        var findings = rule.evaluate(ctx);
        assertThat(findings).extracting(Finding::qualifier)
                .containsExactlyInAnyOrder("UNCONFIRMED_USE", "AWAITING_APPROVAL", "NOT_PROVISIONED");
        assertThat(findings).filteredOn(f -> f.title().startsWith("Nova VPN")).singleElement()
                .satisfies(f -> assertThat(f.severity()).isEqualTo(Severity.MEDIUM));
        assertThat(findings).filteredOn(f -> f.title().startsWith("Orion Portal")).singleElement()
                .satisfies(f -> {
                    assertThat(f.severity()).isEqualTo(Severity.HIGH);
                    assertThat(f.evidenceIds()).containsExactly("EV-01", "EV-02");
                });
    }

    @Test
    void activeVpnIsProvisionedButNotUsable() {
        var vpn = context("ONB-002").access().stream().filter(r -> r.system().equals("Nova VPN")).findFirst().orElseThrow();
        assertThat(vpn.has(AccessState.PROVISIONED)).isTrue();
        assertThat(vpn.has(AccessState.USABLE)).isFalse();
        assertThat(vpn.gap()).isEqualTo(AccessGap.UNCONFIRMED_USE);
    }

    @Test
    void irisAccessExpectedNextWeekSince20SepIsStillOpen() {
        assertThat(rule.evaluate(context("ONB-007"))).singleElement()
                .satisfies(f -> assertThat(f.severity()).isEqualTo(Severity.HIGH));
    }

    @Test
    void owensSelfReportedToolsAreNotFlaggedButNotComplete() {
        var ctx = context("ONB-010");
        assertThat(rule.evaluate(ctx)).isEmpty();
        assertThat(ctx.access()).singleElement().satisfies(r -> {
            assertThat(r.selfReportedOnly()).isTrue();
            assertThat(r.isComplete()).isFalse();
        });
    }
}
