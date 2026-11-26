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

class ConflictResolverTest {

    private final ConflictResolver resolver = new AuthorityConflictResolver();

    @Test
    void eva() {
        assertThat(resolver.resolve(context("ONB-005"))).singleElement().satisfies(c -> {
            assertThat(c.resolvedLevel()).isEqualTo(ReadinessLevel.READY_WITH_SUPPORT);
            assertThat(c.winning().source()).isEqualTo(SourceRole.TECHNICAL_LEAD);
            assertThat(c.winning().evidenceId()).isEqualTo("EV-03");
            assertThat(c.rejected()).extracting(Claim::evidenceId).containsExactly("EV-04");
            assertThat(c.severity()).as("Line Manager claimed premature closure").isEqualTo(Severity.HIGH);
            assertThat(c.requiresHuman()).isFalse();
            assertThat(c.note()).contains("Do not close onboarding");
        });
    }

    @Test
    void owen() {
        assertThat(resolver.resolve(context("ONB-010"))).singleElement().satisfies(c -> {
            assertThat(c.resolvedLevel()).isEqualTo(ReadinessLevel.PARTIALLY_READY);
            assertThat(c.winning().source()).isEqualTo(SourceRole.PMO_TRACKER);
            assertThat(c.rejected()).singleElement().satisfies(r -> {
                assertThat(r.source()).isEqualTo(SourceRole.EMPLOYEE);
                assertThat(r.weight()).isLessThan(c.winning().weight());
            });
            assertThat(c.severity()).isEqualTo(Severity.MEDIUM);
            assertThat(c.note()).contains("Candidate for Ready with Support");
        });
    }

    @Test
    void noConflictWhenSourcesAgreeOrOnlyOneClaim() {
        assertThat(resolver.resolve(context("ONB-002"))).isEmpty();
        assertThat(resolver.resolve(context("ONB-001"))).isEmpty();
    }

    @Test
    void equalAuthorityNewerEvidenceWins() {
        CaseContext ctx = withClaims("ONB-005",
                claim("EV-03", ReadinessLevel.READY_WITH_SUPPORT, SourceRole.TECHNICAL_LEAD, LocalDate.of(2026, 10, 13)),
                claim("EV-04", ReadinessLevel.PARTIALLY_READY, SourceRole.KT_OWNER, LocalDate.of(2026, 10, 10)));
        assertThat(resolver.resolve(ctx)).singleElement().satisfies(c -> {
            assertThat(c.resolvedLevel()).isEqualTo(ReadinessLevel.READY_WITH_SUPPORT);
            assertThat(c.ruleApplied()).contains("newer evidence wins");
            assertThat(c.requiresHuman()).isFalse();
        });
    }

    @Test
    void equalAuthorityAndDateIsUnresolvedAndGoesToHuman() {
        LocalDate d = LocalDate.of(2026, 10, 13);
        CaseContext ctx = withClaims("ONB-005",
                claim("EV-03", ReadinessLevel.READY_WITH_SUPPORT, SourceRole.TECHNICAL_LEAD, d),
                claim("EV-04", ReadinessLevel.PARTIALLY_READY, SourceRole.TECHNICAL_MANAGER, d));
        assertThat(resolver.resolve(ctx)).singleElement().satisfies(c -> {
            assertThat(c.requiresHuman()).isTrue();
            assertThat(c.severity()).isEqualTo(Severity.HIGH);
            assertThat(c.ruleApplied()).contains("UNRESOLVED");
        });
    }

    @Test
    void finalReadyCannotWinFromANonTechnicalOwner() {
        CaseContext ctx = withClaims("ONB-010",
                claim("EV-06", ReadinessLevel.FINAL_READY, SourceRole.LINE_MANAGER, LocalDate.of(2026, 10, 14)));
        assertThat(resolver.resolve(ctx)).singleElement()
                .satisfies(c -> assertThat(c.resolvedLevel()).isEqualTo(ReadinessLevel.PARTIALLY_READY));
    }

    /** Replaces the evidenced readiness claims of a case (the tracker claim stays). */
    private static CaseContext withClaims(String caseId, Fact... claims) {
        CaseContext ctx = context(caseId);
        List<Fact> facts = new ArrayList<>(ctx.facts().stream()
                .filter(f -> f.factType() != FactType.READINESS_CLAIM || f.evidenceId().equals(ctx.trackerId())).toList());
        facts.addAll(List.of(claims));
        return ctx.withFacts(facts);
    }

    private static Fact claim(String evidenceId, ReadinessLevel level, SourceRole role, LocalDate date) {
        return new Fact(evidenceId, "TEST", FactType.READINESS_CLAIM, "Technical readiness", level.name(), role, date,
                "quote " + evidenceId, Confidence.HIGH, FactOrigin.FIXTURE);
    }
}
