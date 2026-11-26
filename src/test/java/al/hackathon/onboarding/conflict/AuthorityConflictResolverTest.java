package al.hackathon.onboarding.conflict;

import static al.hackathon.onboarding.TestFixtures.context;
import static org.assertj.core.api.Assertions.assertThat;

import al.hackathon.onboarding.domain.Claim;
import al.hackathon.onboarding.domain.Confidence;
import al.hackathon.onboarding.domain.Fact;
import al.hackathon.onboarding.domain.FactOrigin;
import al.hackathon.onboarding.domain.FactType;
import al.hackathon.onboarding.domain.ReadinessLevel;
import al.hackathon.onboarding.domain.Severity;
import al.hackathon.onboarding.domain.SourceRole;
import al.hackathon.onboarding.rules.CaseContext;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Issue #7 — source-authority matrix decides; newer wins on equal authority; otherwise a human decides. */
class AuthorityConflictResolverTest {

    private final AuthorityConflictResolver resolver = new AuthorityConflictResolver();

    private static CaseContext plus(CaseContext ctx, Fact... extra) {
        List<Fact> facts = new ArrayList<>(ctx.facts());
        facts.addAll(List.of(extra));
        return ctx.withFacts(facts);
    }

    private static Fact claim(String evidenceId, String caseId, ReadinessLevel level, SourceRole role, LocalDate date) {
        return new Fact(evidenceId, caseId, FactType.READINESS_CLAIM, "Technical readiness", level.name(), role, date,
                "quote", Confidence.HIGH, FactOrigin.FIXTURE);
    }

    @Test
    void eva_technicalLeadWins_readyWithSupport_highBecauseClosureIsPremature() {
        var c = resolver.resolve(context("ONB-005")).getFirst();
        assertThat(c.resolvedLevel()).isEqualTo(ReadinessLevel.READY_WITH_SUPPORT);
        assertThat(c.winning().source()).isEqualTo(SourceRole.TECHNICAL_LEAD);
        assertThat(c.winning().evidenceId()).isEqualTo("EV-03");
        assertThat(c.supporting()).extracting(Claim::evidenceId).containsExactly("TRK-ONB-005");
        assertThat(c.rejected()).singleElement().satisfies(r -> {
            assertThat(r.source()).isEqualTo(SourceRole.LINE_MANAGER);
            assertThat(r.level()).isEqualTo(ReadinessLevel.FINAL_READY);
        });
        assertThat(c.severity()).isEqualTo(Severity.HIGH);
        assertThat(c.requiresHuman()).isFalse();
        assertThat(c.note()).contains("Do not close onboarding").contains("Two complex scenarios still need to be covered.");
        assertThat(c.ruleApplied()).contains("Technical Lead 100").contains("Line Manager 60");
    }

    @Test
    void owen_selfReportHasTheLowestWeight() {
        var c = resolver.resolve(context("ONB-010")).getFirst();
        assertThat(c.resolvedLevel()).isEqualTo(ReadinessLevel.PARTIALLY_READY);
        assertThat(c.winning().source()).isEqualTo(SourceRole.PMO_TRACKER);
        assertThat(c.rejected()).singleElement().satisfies(r -> {
            assertThat(r.source()).isEqualTo(SourceRole.EMPLOYEE);
            assertThat(r.weight()).isEqualTo(20);
        });
        assertThat(c.severity()).isEqualTo(Severity.MEDIUM);
        assertThat(c.note()).contains("Candidate for Ready with Support");
    }

    @Test
    void noConflictWhenAllSourcesAgreeOrThereIsOnlyOne() {
        assertThat(resolver.resolve(context("ONB-001"))).isEmpty();
        assertThat(resolver.resolve(context("ONB-002"))).isEmpty();
    }

    @Test
    void equalAuthority_newerEvidenceWins() {
        var ctx = plus(context("ONB-001"),
                claim("X-OLD", "ONB-001", ReadinessLevel.SHADOWING, SourceRole.TECHNICAL_LEAD, LocalDate.of(2026, 10, 6)),
                claim("X-NEW", "ONB-001", ReadinessLevel.SUPPORTED_EXECUTION, SourceRole.KT_OWNER, LocalDate.of(2026, 10, 12)));
        var c = resolver.resolve(ctx).getFirst();
        assertThat(c.resolvedLevel()).isEqualTo(ReadinessLevel.SUPPORTED_EXECUTION);
        assertThat(c.winning().evidenceId()).isEqualTo("X-NEW");
        assertThat(c.ruleApplied()).contains("newer evidence wins");
        assertThat(c.requiresHuman()).isFalse();
    }

    @Test
    void equalAuthorityAndSameDate_isUnresolvedAndEscalatedToAHuman() {
        var day = LocalDate.of(2026, 10, 12);
        var ctx = plus(context("ONB-001"),
                claim("X-A", "ONB-001", ReadinessLevel.SHADOWING, SourceRole.TECHNICAL_LEAD, day),
                claim("X-B", "ONB-001", ReadinessLevel.PARTIALLY_READY, SourceRole.TECHNICAL_MANAGER, day));
        var c = resolver.resolve(ctx).getFirst();
        assertThat(c.requiresHuman()).isTrue();
        assertThat(c.severity()).isEqualTo(Severity.HIGH);
        assertThat(c.ruleApplied()).contains("UNRESOLVED");
    }

    @Test
    void finalReadyFromANonTechnicalSourceCanNeverWin() {
        var ctx = plus(context("ONB-001"),
                claim("X-LM", "ONB-001", ReadinessLevel.FINAL_READY, SourceRole.LINE_MANAGER, LocalDate.of(2026, 10, 13)));
        var c = resolver.resolve(ctx).getFirst();
        assertThat(c.resolvedLevel()).isNotEqualTo(ReadinessLevel.FINAL_READY);
        assertThat(c.severity()).isEqualTo(Severity.HIGH);
    }
}
