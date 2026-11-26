package al.hackathon.onboarding.planning;

import static al.hackathon.onboarding.TestFixtures.context;
import static org.assertj.core.api.Assertions.assertThat;

import al.hackathon.onboarding.TestFixtures;
import al.hackathon.onboarding.conflict.AuthorityConflictResolver;
import al.hackathon.onboarding.domain.Fact;
import al.hackathon.onboarding.domain.NextAction;
import al.hackathon.onboarding.domain.Severity;
import al.hackathon.onboarding.domain.SourceRole;
import al.hackathon.onboarding.rules.CaseContext;
import al.hackathon.onboarding.rules.RuleBasedGapDetector;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.junit.jupiter.api.Test;

class NextActionPlannerTest {

    private final NextActionPlanner planner = new RuleBasedActionPlanner();

    private List<NextAction> plan(CaseContext ctx) {
        return planner.plan(ctx, RuleBasedGapDetector.withAllRules().detect(ctx), new AuthorityConflictResolver().resolve(ctx));
    }

    @Test
    void leo() {
        NextAction orion = plan(context("ONB-002")).stream()
                .filter(a -> a.action().contains("Orion Portal")).findFirst().orElseThrow();
        assertThat(orion.action()).startsWith("Chase Access Support for Leo's Orion Portal").contains("approval");
        assertThat(orion.ownerRole()).isEqualTo(SourceRole.ACCESS_SUPPORT);
        assertThat(orion.ownerNameUnknown()).isTrue();
        assertThat(orion.priority()).isEqualTo(Severity.HIGH);
        assertThat(orion.dueDate()).isEqualTo(LocalDate.of(2026, 10, 15));
        assertThat(orion.linkedFindingIds()).isNotEmpty();
        assertThat(orion.draftMessage()).contains("Leo").contains("EV-02").doesNotContainIgnoringCase("password");
    }

    @Test
    void ownerNamesComeOnlyFromTheDataset() {
        Set<String> people = new HashSet<>();
        TestFixtures.INGESTION.cases().forEach(c -> {
            people.add(c.name());
            if (c.manager() != null) people.add(c.manager());
        });
        for (var c : TestFixtures.INGESTION.cases()) {
            List<NextAction> actions = plan(context(c.caseId()));
            assertThat(actions).allSatisfy(a -> {
                assertThat(a.dueDate()).isAfter(TestFixtures.PROPS.referenceDate());
                if (a.ownerName() != null) {
                    assertThat(people).contains(a.ownerName());
                    assertThat(a.ownerName()).isEqualTo(c.manager());
                    assertThat(a.ownerRole()).isEqualTo(SourceRole.LINE_MANAGER);
                }
            });
        }
    }

    @Test
    void everyFindingAndConflictBecomesAnAction() {
        CaseContext eva = context("ONB-005");
        assertThat(plan(eva)).singleElement().satisfies(a -> {
            assertThat(a.ownerRole()).isEqualTo(SourceRole.TECHNICAL_LEAD);
            assertThat(a.linkedFindingIds()).containsExactly("ONB-005-CONFLICT-READINESS");
        });
        assertThat(plan(context("ONB-002"))).hasSize(3);
    }

    @Test
    void renamedSystemStillGetsItsAction() {
        CaseContext leo = context("ONB-002");
        String renamed = "Orion Portal (EU) / v2";
        List<Fact> facts = leo.facts().stream()
                .map(f -> f.subject().equals("Orion Portal")
                        ? new Fact(f.evidenceId(), f.employeeCase(), f.factType(), renamed, f.value(), f.sourceRole(), f.date(),
                                f.quote(), f.confidence(), f.origin())
                        : f)
                .toList();
        assertThat(plan(leo.withFacts(facts))).map(NextAction::action).filteredOn(Objects::nonNull)
                .anyMatch(a -> a.startsWith("Chase Access Support for Leo's " + renamed + " application-owner approval"));
    }
}
