package al.hackathon.onboarding.conflict;

import static org.assertj.core.api.Assertions.assertThat;

import al.hackathon.onboarding.TestFixtures;
import al.hackathon.onboarding.ai.GuardedLlm;
import al.hackathon.onboarding.ai.PromptLibrary;
import al.hackathon.onboarding.ai.StubLlm;
import al.hackathon.onboarding.ai.TraceRecorder;
import al.hackathon.onboarding.domain.Claim;
import al.hackathon.onboarding.domain.Conflict;
import al.hackathon.onboarding.domain.FactOrigin;
import al.hackathon.onboarding.domain.ReadinessLevel;
import al.hackathon.onboarding.domain.Severity;
import al.hackathon.onboarding.domain.SourceRole;
import al.hackathon.onboarding.rules.CaseContext;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** #15: the LLM explains Eva's conflict but can never change who wins or the resolved level. */
class ConflictExplainerTest {

    static final LocalDate D = LocalDate.of(2026, 10, 13);
    final CaseContext eva = TestFixtures.context("ONB-005");
    final Conflict conflict = new Conflict("C-1", "ONB-005", "TECHNICAL_READINESS", "Technical readiness",
            ReadinessLevel.READY_WITH_SUPPORT,
            new Claim(ReadinessLevel.READY_WITH_SUPPORT, SourceRole.TECHNICAL_LEAD, 100, D, "EV-03",
                    "The Technical Lead classifies her as Ready with Support."),
            List.of(),
            List.of(new Claim(ReadinessLevel.FINAL_READY, SourceRole.LINE_MANAGER, 60, D, "EV-04",
                    "The Line Manager considers onboarding closed.")),
            "authority: Technical Lead > Line Manager", Severity.HIGH, false, null, null, null);

    private ConflictExplainer explainer(StubLlm llm, boolean live) {
        return new ConflictExplainer(new GuardedLlm(live ? StubLlm.live() : StubLlm.offline(), llm,
                new PromptLibrary(), new TraceRecorder()));
    }

    @Test
    void offlineUsesCitedTemplate() {
        StubLlm llm = new StubLlm();
        Conflict c = explainer(llm, false).explain(eva, conflict);
        assertThat(c.explanationOrigin()).isEqualTo(FactOrigin.RULE);
        assertThat(c.explanation()).contains("[EV-03]", "[EV-04]", "Technical Lead", "Ready with Support");
        assertThat(llm.calls).isZero();
    }

    @Test
    void liveExplanationIsAcceptedButDecisionIsUntouched() {
        StubLlm llm = new StubLlm().reply("The Technical Lead's assessment [EV-03] outranks the Line Manager [EV-04]; "
                + "two complex scenarios remain, so Eva stays Ready with Support until the TL validates her.");
        Conflict c = explainer(llm, true).explain(eva, conflict);
        assertThat(c.explanationOrigin()).isEqualTo(FactOrigin.LLM);
        assertThat(c.resolvedLevel()).isEqualTo(conflict.resolvedLevel());
        assertThat(c.winning()).isEqualTo(conflict.winning());
        assertThat(c.rejected()).isEqualTo(conflict.rejected());
    }

    @Test
    void uncitedOrInventedCitationsFallBackToTemplate() {
        StubLlm llm = new StubLlm().reply("Eva is fine, close it.", "Per [EV-99] she is ready.");
        Conflict c = explainer(llm, true).explain(eva, conflict);
        assertThat(c.explanationOrigin()).isEqualTo(FactOrigin.FALLBACK);
        assertThat(c.explanation()).contains("[EV-03]");
        assertThat(llm.calls).isEqualTo(2);
    }

    @Test
    void explanationChecksRefuseEmailsAndCredentials() {
        Set<String> allowed = Set.of("EV-03");
        assertThat(GuardedLlm.checkExplanation("Ask tl@example.com [EV-03]", 100, allowed)).anyMatch(e -> e.contains("e-mail"));
        assertThat(GuardedLlm.checkExplanation("password: x [EV-03]", 100, allowed)).anyMatch(e -> e.contains("credential"));
        assertThat(GuardedLlm.checkExplanation("ok [EV-03]", 100, allowed)).isEmpty();
    }
}
