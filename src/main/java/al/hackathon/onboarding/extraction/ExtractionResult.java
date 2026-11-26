package al.hackathon.onboarding.extraction;

import al.hackathon.onboarding.domain.Fact;
import al.hackathon.onboarding.domain.FactOrigin;
import java.util.List;

public record ExtractionResult(String evidenceId, List<Fact> facts, FactOrigin origin, List<String> warnings) {
}
