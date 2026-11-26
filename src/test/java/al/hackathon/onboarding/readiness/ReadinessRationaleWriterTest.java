package al.hackathon.onboarding.readiness;

import static org.assertj.core.api.Assertions.assertThat;

import al.hackathon.onboarding.TestFixtures;
import al.hackathon.onboarding.ai.GuardedLlm;
import al.hackathon.onboarding.ai.PromptLibrary;
import al.hackathon.onboarding.ai.StubLlm;
import al.hackathon.onboarding.ai.TraceRecorder;
import al.hackathon.onboarding.domain.Confidence;
import al.hackathon.onboarding.domain.EvidenceRef;
import al.hackathon.onboarding.domain.FactOrigin;
import al.hackathon.onboarding.domain.ReadinessAssessment;
import al.hackathon.onboarding.domain.ReadinessLevel;
import java.util.List;
import org.junit.jupiter.api.Test;

/** #15: the rationale text may come from the LLM; level, confidence and evidence never do. */
class ReadinessRationaleWriterTest {

    final ReadinessAssessment leo = new ReadinessAssessment(ReadinessLevel.SUPPORTED_EXECUTION, Confidence.MEDIUM,
            "Access incomplete caps the level", List.of(),
            List.of(new EvidenceRef("EV-02", "Orion Portal is still awaiting application-owner approval.", "Access Support · 2026-10-14")),
            List.of("Technical-owner validation"), List.of("ACCESS_INCOMPLETE caps at Supported Execution"),
            "Rule rationale: Orion Portal and Helix Service Desk are not usable yet [EV-02].", FactOrigin.RULE);

    private ReadinessRationaleWriter writer(StubLlm llm, boolean live) {
        return new ReadinessRationaleWriter(new GuardedLlm(live ? StubLlm.live() : StubLlm.offline(), llm,
                new PromptLibrary(), new TraceRecorder()));
    }

    @Test
    void offlineKeepsTheRuleRationale() {
        ReadinessAssessment a = writer(new StubLlm(), false).explain(TestFixtures.context("ONB-002"), leo);
        assertThat(a.rationale()).isEqualTo(leo.rationale());
        assertThat(a.rationaleOrigin()).isEqualTo(FactOrigin.RULE);
    }

    @Test
    void liveRationaleNeverChangesTheAssessment() {
        StubLlm llm = new StubLlm().reply("Leo is capped at Supported Execution because Orion Portal still awaits approval [EV-02].");
        ReadinessAssessment a = writer(llm, true).explain(TestFixtures.context("ONB-002"), leo);
        assertThat(a.rationaleOrigin()).isEqualTo(FactOrigin.LLM);
        assertThat(a.suggestedLevel()).isEqualTo(leo.suggestedLevel());
        assertThat(a.confidence()).isEqualTo(leo.confidence());
        assertThat(a.contradictingEvidence()).isEqualTo(leo.contradictingEvidence());
    }

    @Test
    void invalidRationaleFallsBack() {
        StubLlm llm = new StubLlm().reply("He's ready.", "He's ready, trust me.");
        ReadinessAssessment a = writer(llm, true).explain(TestFixtures.context("ONB-002"), leo);
        assertThat(a.rationaleOrigin()).isEqualTo(FactOrigin.FALLBACK);
        assertThat(a.rationale()).isEqualTo(leo.rationale());
    }
}
