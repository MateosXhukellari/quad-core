package al.hackathon.onboarding.readiness;

import static al.hackathon.onboarding.TestFixtures.context;
import static org.assertj.core.api.Assertions.assertThat;

import al.hackathon.onboarding.TestFixtures;
import al.hackathon.onboarding.conflict.AuthorityConflictResolver;
import al.hackathon.onboarding.domain.Confidence;
import al.hackathon.onboarding.domain.Fact;
import al.hackathon.onboarding.domain.FactOrigin;
import al.hackathon.onboarding.domain.FactType;
import al.hackathon.onboarding.domain.ReadinessAssessment;
import al.hackathon.onboarding.domain.ReadinessLevel;
import al.hackathon.onboarding.domain.SourceRole;
import al.hackathon.onboarding.rules.CaseContext;
import al.hackathon.onboarding.rules.ChecklistEvaluator;
import al.hackathon.onboarding.rules.RuleBasedGapDetector;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Issue #8 — every cap and the stale-confidence rule. */
class RuleBasedReadinessAssessorTest {

    private final RuleBasedReadinessAssessor assessor = new RuleBasedReadinessAssessor();

    private static ReadinessAssessment assess(CaseContext ctx) {
        var findings = RuleBasedGapDetector.withAllRules().detect(ctx);
        var conflicts = new AuthorityConflictResolver().resolve(ctx);
        return new RuleBasedReadinessAssessor().assess(ctx, findings, conflicts, new ChecklistEvaluator().evaluate(ctx, findings));
    }

    private static CaseContext withClaim(CaseContext ctx, ReadinessLevel level, SourceRole role) {
        List<Fact> facts = new ArrayList<>(ctx.facts());
        facts.add(new Fact("X-1", ctx.caseId(), FactType.READINESS_CLAIM, "Technical readiness", level.name(), role,
                LocalDate.of(2026, 10, 14), "quote", Confidence.HIGH, FactOrigin.FIXTURE));
        return ctx.withFacts(facts);
    }

    @Test
    void leo_incompleteAccessCapsAtSupportedExecution() {
        var a = assess(withClaim(context("ONB-002"), ReadinessLevel.READY_WITH_SUPPORT, SourceRole.TECHNICAL_LEAD));
        assertThat(a.suggestedLevel()).isEqualTo(ReadinessLevel.SUPPORTED_EXECUTION);
        assertThat(a.rulesApplied()).anyMatch(r -> r.startsWith("R5 Access not usable → capped"));
    }

    @Test
    void leo_realDataIsPreOnboardingAndTheCapHasNoEffect() {
        var a = assess(context("ONB-002"));
        assertThat(a.suggestedLevel()).isEqualTo(ReadinessLevel.PRE_ONBOARDING);
        assertThat(a.missingEvidence()).anyMatch(m -> m.contains("Orion Portal is usable"));
    }

    @Test
    void finalReadyWithoutTechnicalOwnerValidationIsCappedAtReadyWithSupport() {
        var a = assess(withClaim(context("ONB-006"), ReadinessLevel.FINAL_READY, SourceRole.LINE_MANAGER));
        assertThat(a.suggestedLevel()).isNotEqualTo(ReadinessLevel.FINAL_READY);
    }

    @Test
    void finalReadyValidatedByTheTechnicalLeadIsAllowed() {
        var a = assess(withClaim(context("ONB-006"), ReadinessLevel.FINAL_READY, SourceRole.TECHNICAL_LEAD));
        assertThat(a.suggestedLevel()).isEqualTo(ReadinessLevel.FINAL_READY);
        assertThat(a.confidence()).isEqualTo(Confidence.HIGH);
    }

    @Test
    void missingProjectMeansCannotAssess() {
        assertThat(assess(context("ONB-003")).suggestedLevel()).isEqualTo(ReadinessLevel.CANNOT_ASSESS);
        assertThat(assess(context("ONB-009")).suggestedLevel()).isEqualTo(ReadinessLevel.CANNOT_ASSESS);
        assertThat(assess(context("ONB-009")).confidence()).isEqualTo(Confidence.LOW);
    }

    @Test
    void blockedWithoutReasonMeansCannotAssess() {
        assertThat(assess(context("ONB-008")).suggestedLevel()).isEqualTo(ReadinessLevel.CANNOT_ASSESS);
    }

    @Test
    void staleStatusLowersConfidence() {
        var stale = assess(context("ONB-001", e -> TestFixtures.withLastUpdate(e, LocalDate.of(2026, 9, 20))));
        var fresh = assess(context("ONB-001"));
        assertThat(stale.suggestedLevel()).isEqualTo(fresh.suggestedLevel());
        assertThat(stale.rulesApplied()).anyMatch(r -> r.contains("Stale tracker status → confidence lowered"));
        assertThat(context("ONB-005").employee()).isNotNull();
        var evaFresh = assess(context("ONB-005"));
        var evaStale = assess(context("ONB-005", e -> TestFixtures.withLastUpdate(e, LocalDate.of(2026, 9, 25))));
        assertThat(evaFresh.confidence()).isEqualTo(Confidence.HIGH);
        assertThat(evaStale.confidence()).isEqualTo(Confidence.MEDIUM);
    }

    @Test
    void evaIsReadyWithSupportWithEvidenceBothWays() {
        var a = assess(context("ONB-005"));
        assertThat(a.suggestedLevel()).isEqualTo(ReadinessLevel.READY_WITH_SUPPORT);
        assertThat(a.supportingEvidence()).anyMatch(r -> r.evidenceId().equals("EV-03"));
        assertThat(a.contradictingEvidence()).anyMatch(r -> r.evidenceId().equals("EV-04"));
        assertThat(a.missingEvidence()).contains("Technical-owner validation of final readiness");
    }
}
