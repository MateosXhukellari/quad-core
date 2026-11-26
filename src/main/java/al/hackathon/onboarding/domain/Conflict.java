package al.hackathon.onboarding.domain;

import java.util.List;

/**
 * Contradictory claims about the same subject, resolved by the source-authority matrix.
 * The LLM only writes {@link #explanation}; it never changes {@link #resolvedLevel}.
 *
 * @param supporting   other claims that agree with the winning claim
 * @param rejected     claims that lost
 * @param requiresHuman true when authority and date could not separate the claims
 */
public record Conflict(
        String id,
        String caseId,
        String domain,
        String subject,
        ReadinessLevel resolvedLevel,
        Claim winning,
        List<Claim> supporting,
        List<Claim> rejected,
        String ruleApplied,
        Severity severity,
        boolean requiresHuman,
        String note,
        String explanation,
        FactOrigin explanationOrigin) {

    public Conflict withExplanation(String text, FactOrigin origin) {
        return new Conflict(id, caseId, domain, subject, resolvedLevel, winning, supporting, rejected, ruleApplied,
                severity, requiresHuman, note, text, origin);
    }

    public List<String> evidenceIds() {
        java.util.List<String> ids = new java.util.ArrayList<>();
        ids.add(winning.evidenceId());
        supporting.forEach(c -> ids.add(c.evidenceId()));
        rejected.forEach(c -> ids.add(c.evidenceId()));
        return ids.stream().distinct().toList();
    }
}
