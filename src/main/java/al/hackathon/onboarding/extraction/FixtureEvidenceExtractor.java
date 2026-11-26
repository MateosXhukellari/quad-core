package al.hackathon.onboarding.extraction;

import al.hackathon.onboarding.config.Json;
import al.hackathon.onboarding.domain.EvidenceItem;
import al.hackathon.onboarding.domain.Fact;
import al.hackathon.onboarding.domain.FactOrigin;
import al.hackathon.onboarding.ingestion.IngestionAgent;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * OFFLINE implementation: returns hand-written extractions from {@code data/fixtures/extractions.json}.
 * The fixtures go through the same {@link FactValidator} at start-up, so they obey the same guardrails as LLM output.
 */
@Component
public class FixtureEvidenceExtractor implements EvidenceExtractor {

    record FixtureFile(String promptVersion, List<Fact> facts) {
    }

    static final String MOCK_FIXTURES = "data/mock/fixtures/extractions.json";

    private final Map<String, List<Fact>> byEvidence;

    public FixtureEvidenceExtractor(IngestionAgent ingestion, FactValidator validator) {
        List<Fact> facts = new java.util.ArrayList<>(
                Json.readClasspath("data/fixtures/extractions.json", FixtureFile.class).facts());
        if (!ingestion.mockCaseIds().isEmpty()) {
            // #54: offline extractions for the fictional test cases, under the same validation
            facts.addAll(Json.readClasspath(MOCK_FIXTURES, FixtureFile.class).facts());
        }
        Map<String, EvidenceItem> items = ingestion.allEvidence().stream()
                .collect(Collectors.toMap(EvidenceItem::id, e -> e));
        for (Fact f : facts) {
            EvidenceItem item = items.get(f.evidenceId());
            if (item == null) {
                throw new IllegalStateException("Fixture references unknown evidence " + f.evidenceId());
            }
            List<String> errors = validator.validate(f, item);
            if (!errors.isEmpty()) {
                throw new IllegalStateException("Invalid fixture fact: " + errors);
            }
        }
        this.byEvidence = facts.stream()
                .map(f -> f.withOrigin(FactOrigin.FIXTURE))
                .collect(Collectors.groupingBy(Fact::evidenceId));
    }

    @Override
    public ExtractionResult extract(EvidenceItem item) {
        return new ExtractionResult(item.id(), byEvidence.getOrDefault(item.id(), List.of()), FactOrigin.FIXTURE, List.of());
    }

    public List<Fact> factsFor(String evidenceId) {
        return byEvidence.getOrDefault(evidenceId, List.of());
    }
}
