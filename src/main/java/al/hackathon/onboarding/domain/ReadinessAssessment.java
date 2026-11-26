package al.hackathon.onboarding.domain;

import java.util.List;

/** The copilot's SUGGESTION. Only a coordinator decision changes the official status. */
public record ReadinessAssessment(
        ReadinessLevel suggestedLevel,
        Confidence confidence,
        String basis,
        List<EvidenceRef> supportingEvidence,
        List<EvidenceRef> contradictingEvidence,
        List<String> missingEvidence,
        List<String> rulesApplied,
        String rationale,
        FactOrigin rationaleOrigin) {

    public ReadinessAssessment withRationale(String text, FactOrigin origin) {
        return new ReadinessAssessment(suggestedLevel, confidence, basis, supportingEvidence, contradictingEvidence,
                missingEvidence, rulesApplied, text, origin);
    }
}
