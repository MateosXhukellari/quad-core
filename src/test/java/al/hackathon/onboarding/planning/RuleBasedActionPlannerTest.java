package al.hackathon.onboarding.planning;

import static al.hackathon.onboarding.TestFixtures.context;
import static org.assertj.core.api.Assertions.assertThat;

import al.hackathon.onboarding.TestFixtures;
import al.hackathon.onboarding.conflict.AuthorityConflictResolver;
import al.hackathon.onboarding.domain.NextAction;
import al.hackathon.onboarding.domain.Severity;
import al.hackathon.onboarding.domain.SourceRole;
import al.hackathon.onboarding.rules.RuleBasedGapDetector;
import al.hackathon.onboarding.domain.Confidence;
import al.hackathon.onboarding.domain.Fact;
import al.hackathon.onboarding.domain.FactOrigin;
import al.hackathon.onboarding.domain.FactType;
import al.hackathon.onboarding.rules.AccessIncompleteRule;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Issue #9 — every gap/conflict becomes an owned action; nobody is invented. */
class RuleBasedActionPlannerTest {

    private final RuleBasedActionPlanner planner = new RuleBasedActionPlanner();

    private List<NextAction> plan(String caseId) {
        var ctx = context(caseId);
        return planner.plan(ctx, RuleBasedGapDetector.withAllRules().detect(ctx), new AuthorityConflictResolver().resolve(ctx));
    }

    @Test
    void leo_chaseAccessSupportForOrionPortalApproval() {
        var orion = plan("ONB-002").stream().filter(a -> a.action().contains("Orion Portal")).findFirst().orElseThrow();
        assertThat(orion.action()).isEqualTo(
                "Chase Access Support for Leo's Orion Portal application-owner approval (requested 07-Oct, still pending 14-Oct)");
        assertThat(orion.ownerRole()).isEqualTo(SourceRole.ACCESS_SUPPORT);
        assertThat(orion.ownerNameUnknown()).isTrue();
        assertThat(orion.dueDate()).isEqualTo(LocalDate.of(2026, 10, 15));
        assertThat(orion.priority()).isEqualTo(Severity.HIGH);
        assertThat(orion.draftMessage()).contains("Hi Access Support team,").contains("EV-02").doesNotContain("@");
    }

    @Test
    void leo_vpnUsabilityGoesToTheNamedLineManager() {
        var vpn = plan("ONB-002").stream().filter(a -> a.action().contains("Nova VPN")).findFirst().orElseThrow();
        assertThat(vpn.ownerRole()).isEqualTo(SourceRole.LINE_MANAGER);
        assertThat(vpn.ownerName()).isEqualTo("Sara Neri");
        assertThat(vpn.dueDate()).isEqualTo(LocalDate.of(2026, 10, 19)).as("MEDIUM = +3 business days");
    }

    @Test
    void noOwnerNameAppearsThatIsNotInTheDataset() {
        Set<String> dataset = new HashSet<>();
        TestFixtures.INGESTION.cases().forEach(c -> {
            dataset.add(c.name());
            if (c.manager() != null) dataset.add(c.manager());
        });
        TestFixtures.INGESTION.cases().forEach(c -> plan(c.caseId()).forEach(a -> {
            if (a.ownerName() != null) {
                assertThat(dataset).contains(a.ownerName());
                assertThat(a.ownerName()).isEqualTo(c.manager());
            }
        }));
    }

    @Test
    void everyFindingAndConflictGetsAnAction() {
        var ctx = context("ONB-005");
        var actions = plan("ONB-005");
        assertThat(actions).singleElement().satisfies(a -> {
            assertThat(a.ownerRole()).isEqualTo(SourceRole.TECHNICAL_LEAD);
            assertThat(a.linkedFindingIds()).containsExactly("ONB-005-CONFLICT-READINESS");
            assertThat(a.action()).contains("Luca Gray").contains("not closed");
        });
        assertThat(ctx).isNotNull();
        assertThat(plan("ONB-006")).as("Noah: nothing open").isEmpty();
    }

    @Test
    void missingManagerGoesToHrWithoutAName() {
        var a = plan("ONB-004").stream().filter(x -> x.ownerRole() == SourceRole.HR).findFirst().orElseThrow();
        assertThat(a.ownerDisplay()).isEqualTo("HR (owner name unknown)");
    }

    /** #33: the planner finds the access record through AccessIncompleteRule.recordFor, not by rebuilding ids. */
    @Test
    void unusualSystemNamesStillMapBackToTheirAccessRecord() {
        var base = context("ONB-001");
        var facts = new ArrayList<>(base.facts());
        facts.add(new Fact("X-1", "ONB-001", FactType.ACCESS_STATE, "Jira (Cloud) / Prod-EU #2", "AWAITING_APPROVAL",
                SourceRole.ACCESS_SUPPORT, LocalDate.of(2026, 10, 13), "quote", Confidence.HIGH, FactOrigin.FIXTURE));
        var ctx = base.withFacts(facts);
        var findings = RuleBasedGapDetector.withAllRules().detect(ctx);
        var access = findings.stream().filter(f -> f.type() == al.hackathon.onboarding.domain.FindingType.ACCESS_INCOMPLETE).findFirst().orElseThrow();
        assertThat(new AccessIncompleteRule().recordFor(ctx, access)).hasValueSatisfying(r -> assertThat(r.system()).isEqualTo("Jira (Cloud) / Prod-EU #2"));
        var actions = planner.plan(ctx, findings, List.of());
        assertThat(actions).anySatisfy(a -> {
            assertThat(a.action()).startsWith("Chase Access Support for Mila's Jira (Cloud) / Prod-EU #2 application-owner approval");
            assertThat(a.linkedFindingIds()).containsExactly(access.id());
        });
    }
}
