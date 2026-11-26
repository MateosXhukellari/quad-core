package al.hackathon.onboarding.ingestion;

import al.hackathon.onboarding.domain.Confidence;
import al.hackathon.onboarding.domain.EmployeeCase;
import al.hackathon.onboarding.domain.Fact;
import al.hackathon.onboarding.domain.FactOrigin;
import al.hackathon.onboarding.domain.FactType;
import al.hackathon.onboarding.domain.ReadinessLevel;
import al.hackathon.onboarding.domain.SourceRole;
import java.util.List;

/**
 * Deterministic facts derived from the tracker row itself: if the tracker status names a readiness level it
 * becomes a READINESS_CLAIM with source PMO_TRACKER (low authority), cited as {@code TRK-<caseId>}.
 */
public final class TrackerFacts {

    private TrackerFacts() {
    }

    public static List<Fact> derive(EmployeeCase c) {
        if (c.lastUpdate() == null) {
            return List.of();
        }
        return ReadinessLevel.fromTrackerStatus(c.trackerStatus())
                .map(level -> List.of(new Fact(c.trackerEvidenceId(), c.caseId(), FactType.READINESS_CLAIM,
                        "Technical readiness", level.name(), SourceRole.PMO_TRACKER, c.lastUpdate(),
                        "Status: " + c.trackerStatus(), Confidence.MEDIUM, FactOrigin.TRACKER)))
                .orElse(List.of());
    }
}
