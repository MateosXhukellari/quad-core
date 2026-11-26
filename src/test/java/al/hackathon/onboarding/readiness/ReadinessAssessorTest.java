package al.hackathon.onboarding.readiness;

import static al.hackathon.onboarding.TestFixtures.context;
import static org.assertj.core.api.Assertions.assertThat;

import al.hackathon.onboarding.TestFixtures;
import al.hackathon.onboarding.conflict.AuthorityConflictResolver;
import al.hackathon.onboarding.domain.Confidence;
import al.hackathon.onboarding.domain.Fact;
import al.hackathon.onboarding.domain.FactOrigin;
import al.hackathon.onboarding.domain.FactType;
import al.hackathon.onboarding.domain.Finding;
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

class ReadinessAssessorTest {

    private final ReadinessAssessor assessor = new RuleBasedReadinessAssessor();

    private ReadinessAssessment assess(CaseContext ctx) {
        List<Finding> findings = RuleBasedGapDetector.withAllRules().detect(ctx);
        return assessor.assess(ctx, findings, new AuthorityConflictResolver().resolve(ctx),
                new ChecklistEvaluator().evaluate(ctx, findings));
    }

    @Test
    void leoIsCappedAtSupportedExecution() {
        ReadinessAssessment real = assess(context("ONB-002"));
        assertThat(real.suggestedLevel().isAbove(ReadinessLevel.SUPPORTED_EXECUTION)).isFalse();
        assertThat(real.rulesApplied()).anyMatch(r -> r.startsWith("R5"));
        assertThat(real.missingEvidence()).anyMatch(m -> m.contains("Orion Portal"));

        ReadinessAssessment optimistic = assess(context("ONB-002", e -> TestFixtures.withStatus(e, "Ready with Support")));
        assertThat(optimistic.suggestedLevel()).isEqualTo(ReadinessLevel.SUPPORTED_EXECUTION);
        assertThat(optimistic.rulesApplied()).anyMatch(r -> r.startsWith("R5 Access not usable → capped"));
    }

    @Test
    void linaAndNoraCannotBeAssessedWithoutAProject() {
        for (String id : List.of("ONB-009", "ONB-003")) {
            ReadinessAssessment a = assess(context(id));
            assertThat(a.suggestedLevel()).as(id).isEqualTo(ReadinessLevel.CANNOT_ASSESS);
            assertThat(a.confidence()).isEqualTo(Confidence.LOW);
            assertThat(a.rulesApplied()).anyMatch(r -> r.startsWith("R1"));
            assertThat(a.missingEvidence()).contains("Project assignment and exact role");
        }
    }

    @Test
    void noFinalReadyWithoutTechnicalOwnerValidation() {
        ReadinessAssessment a = assess(context("ONB-001", e -> TestFixtures.withStatus(e, "Final Ready")));
        assertThat(a.suggestedLevel()).isEqualTo(ReadinessLevel.READY_WITH_SUPPORT);
        assertThat(a.rulesApplied()).anyMatch(r -> r.startsWith("R6"));
    }

    @Test
    void finalReadyStandsWhenTheTechnicalLeadValidatedIt() {
        CaseContext base = context("ONB-001", e -> TestFixtures.withStatus(e, "Final Ready"));
        List<Fact> facts = new ArrayList<>(base.facts());
        facts.add(new Fact("EV-TL", "ONB-001", FactType.READINESS_CLAIM, "Technical readiness", "FINAL_READY",
                SourceRole.TECHNICAL_LEAD, LocalDate.of(2026, 10, 13), "Mila works independently.", Confidence.HIGH, FactOrigin.FIXTURE));
        ReadinessAssessment a = assess(base.withFacts(facts));
        assertThat(a.suggestedLevel()).isEqualTo(ReadinessLevel.FINAL_READY);
        assertThat(a.rulesApplied()).noneMatch(r -> r.startsWith("R6"));
    }

    @Test
    void staleStatusLowersConfidence() {
        ReadinessAssessment fresh = assess(context("ONB-010"));
        ReadinessAssessment stale = assess(context("ONB-010", e -> TestFixtures.withLastUpdate(e, LocalDate.of(2026, 9, 30))));
        assertThat(fresh.confidence()).isEqualTo(Confidence.MEDIUM);
        assertThat(stale.suggestedLevel()).isEqualTo(fresh.suggestedLevel());
        assertThat(stale.confidence()).isEqualTo(Confidence.LOW);
        assertThat(stale.rulesApplied()).anyMatch(r -> r.startsWith("R7 Stale"));
    }

    @Test
    void evaFollowsTheTechnicalLeadWithHighConfidence() {
        ReadinessAssessment a = assess(context("ONB-005"));
        assertThat(a.suggestedLevel()).isEqualTo(ReadinessLevel.READY_WITH_SUPPORT);
        assertThat(a.confidence()).isEqualTo(Confidence.HIGH);
        assertThat(a.contradictingEvidence()).anyMatch(r -> r.evidenceId().equals("EV-04"));
        assertThat(a.rationale()).contains("Eva");
    }
}
