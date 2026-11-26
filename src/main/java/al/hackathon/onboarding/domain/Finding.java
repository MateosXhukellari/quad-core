package al.hackathon.onboarding.domain;

import java.util.List;

/**
 * Something wrong or missing for one employee. Produced by a deterministic Gap Detector rule.
 *
 * @param qualifier   rule-specific sub-type used by the owner mapping (e.g. AWAITING_APPROVAL, BLOCKED); may be null
 * @param evidenceIds citations — never empty (the tracker row counts as evidence)
 */
public record Finding(
        String id,
        String caseId,
        FindingType type,
        String qualifier,
        Severity severity,
        String title,
        String detail,
        List<String> evidenceIds) {

    public Finding {
        if (evidenceIds == null || evidenceIds.isEmpty()) {
            throw new IllegalArgumentException("Finding " + id + " has no evidence citation");
        }
        evidenceIds = List.copyOf(evidenceIds);
    }

    public String ownerKey() {
        return qualifier == null ? type.name() : type.name() + ":" + qualifier;
    }
}
