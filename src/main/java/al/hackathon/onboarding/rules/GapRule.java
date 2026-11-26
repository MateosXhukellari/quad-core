package al.hackathon.onboarding.rules;

import al.hackathon.onboarding.domain.Finding;
import al.hackathon.onboarding.domain.FindingType;
import java.util.List;

/**
 * A deterministic Gap Detector rule. Sealed: the set of rules is closed, documented in SPEC.md (section 5.3),
 * and each rule has its own unit test.
 */
public sealed interface GapRule
        permits MissingProjectRule, MissingManagerRule, StaleStatusRule, UnansweredRequestRule,
        AccessIncompleteRule, UnverifiedStatusRule, NoReadinessDateRule, NoKtEvidenceRule {

    FindingType type();

    List<Finding> evaluate(CaseContext ctx);

    default String findingId(CaseContext ctx, String suffix) {
        return ctx.caseId() + "-" + type().name() + (suffix == null ? "" : "-" + suffix.replaceAll("[^A-Za-z0-9]+", "_").toUpperCase());
    }
}
