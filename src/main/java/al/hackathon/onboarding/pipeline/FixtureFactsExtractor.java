package al.hackathon.onboarding.pipeline;

import al.hackathon.onboarding.config.Json;
import al.hackathon.onboarding.domain.EvidenceItem;
import al.hackathon.onboarding.domain.Fact;
import al.hackathon.onboarding.domain.FactOrigin;
import al.hackathon.onboarding.extraction.EvidenceExtractor;
import al.hackathon.onboarding.extraction.ExtractionResult;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * OFFLINE Evidence Extractor: returns the hand-written facts from {@code data/fixtures/extractions.json}.
 * shortcut: minimal stand-in until #13/#14 land (no FactValidator, no LLM path); delete it when the real
 * extraction agent is on develop and inject that into {@link OnboardingPipeline} instead.
 */
@Component
class FixtureFactsExtractor implements EvidenceExtractor {

    record FixtureFile(List<Fact> facts) {
    }

    private final Map<String, List<Fact>> byEvidence = Json.readClasspath("data/fixtures/extractions.json", FixtureFile.class)
            .facts().stream().map(f -> f.withOrigin(FactOrigin.FIXTURE)).collect(Collectors.groupingBy(Fact::evidenceId));

    @Override
    public ExtractionResult extract(EvidenceItem item) {
        return new ExtractionResult(item.id(), byEvidence.getOrDefault(item.id(), List.of()), FactOrigin.FIXTURE, List.of());
    }
}
