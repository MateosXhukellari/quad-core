package al.hackathon.onboarding.extraction;

import static org.assertj.core.api.Assertions.assertThat;

import al.hackathon.onboarding.TestFixtures;
import al.hackathon.onboarding.domain.EvidenceItem;
import al.hackathon.onboarding.domain.EvidenceType;
import al.hackathon.onboarding.domain.Fact;
import al.hackathon.onboarding.domain.FactOrigin;
import java.util.List;
import org.junit.jupiter.api.Test;

/** #13: hand-written fixtures cover all 8 evidence items and obey the same guardrails as LLM output. */
class FixtureEvidenceExtractorTest {

    private final FactValidator validator = new FactValidator();
    private final FixtureEvidenceExtractor fixtures = new FixtureEvidenceExtractor(TestFixtures.INGESTION, validator);

    private List<EvidenceItem> evidence() {
        return TestFixtures.INGESTION.allEvidence().stream().filter(e -> e.type() != EvidenceType.TRACKER_ROW).toList();
    }

    @Test
    void everyEvidenceItemHasFixtureFacts() {
        assertThat(evidence()).hasSize(8);
        for (EvidenceItem item : evidence()) {
            ExtractionResult r = fixtures.extract(item);
            assertThat(r.facts()).as(item.id()).isNotEmpty();
            assertThat(r.origin()).isEqualTo(FactOrigin.FIXTURE);
        }
    }

    @Test
    void everyQuoteIsVerbatimAndEveryFactValid() {
        for (EvidenceItem item : evidence()) {
            for (Fact f : fixtures.extract(item).facts()) {
                assertThat(item.body()).as(f.quote()).contains(f.quote());
                assertThat(validator.validate(f, item)).as(item.id() + " " + f.subject()).isEmpty();
                assertThat(f.origin()).isEqualTo(FactOrigin.FIXTURE);
            }
        }
    }

    @Test
    void leoAccessIsReadForTheDemo() {
        EvidenceItem ev02 = evidence().stream().filter(e -> e.id().equals("EV-02")).findFirst().orElseThrow();
        assertThat(fixtures.extract(ev02).facts())
                .extracting(Fact::subject, Fact::value)
                .contains(org.assertj.core.groups.Tuple.tuple("Orion Portal", "AWAITING_APPROVAL"),
                        org.assertj.core.groups.Tuple.tuple("Helix Service Desk", "NOT_PROVISIONED"));
    }

    @Test
    void matchesTheTestCopyUsedByTheRuleTests() {
        for (EvidenceItem item : evidence()) {
            assertThat(fixtures.factsFor(item.id()))
                    .containsExactlyInAnyOrderElementsOf(TestFixtures.FACTS.stream().filter(f -> f.evidenceId().equals(item.id())).toList());
        }
    }
}
