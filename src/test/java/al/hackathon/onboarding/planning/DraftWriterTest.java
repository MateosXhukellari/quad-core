package al.hackathon.onboarding.planning;

import static org.assertj.core.api.Assertions.assertThat;

import al.hackathon.onboarding.TestFixtures;
import al.hackathon.onboarding.ai.PromptLibrary;
import al.hackathon.onboarding.ai.StubLlm;
import al.hackathon.onboarding.ai.TraceRecorder;
import al.hackathon.onboarding.domain.EmployeeCase;
import al.hackathon.onboarding.domain.FactOrigin;
import al.hackathon.onboarding.domain.NextAction;
import al.hackathon.onboarding.domain.Severity;
import al.hackathon.onboarding.domain.SourceRole;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** #15: LLM e-mail drafts are validated; action, owner, due date and priority never change; nothing is sent. */
class DraftWriterTest {

    final EmployeeCase leo = TestFixtures.INGESTION.findCase("ONB-002").orElseThrow();
    final NextAction chase = new NextAction("A-1", "ONB-002", leo.name(),
            "Chase Access Support for Leo's Orion Portal approval", SourceRole.ACCESS_SUPPORT, "Access Support", null,
            LocalDate.of(2026, 10, 15), Severity.HIGH, List.of("F-1"),
            "Template: please chase the Orion Portal approval for Leo.", FactOrigin.RULE);

    private DraftWriter writer(StubLlm llm, boolean live) {
        return new DraftWriter(live ? StubLlm.live() : StubLlm.offline(), llm, new PromptLibrary(), new TraceRecorder(),
                TestFixtures.INGESTION);
    }

    private static String drafts(String message) {
        return "{\"drafts\":[{\"actionId\":\"A-1\",\"draftMessage\":\"" + message + "\"}]}";
    }

    @Test
    void offlineKeepsTemplates() {
        StubLlm llm = new StubLlm();
        assertThat(writer(llm, false).rewrite(leo, List.of(chase))).containsExactly(chase);
        assertThat(llm.calls).isZero();
    }

    @Test
    void validDraftIsUsedAndActionFieldsAreUnchanged() {
        StubLlm llm = new StubLlm().reply(drafts("Hi Access Support team, Leo's Orion Portal account is still awaiting "
                + "application-owner approval (EV-02, 14 Oct). Could you chase it by 15 Oct? PMO / Onboarding Coordinator"));
        NextAction a = writer(llm, true).rewrite(leo, List.of(chase)).getFirst();
        assertThat(a.draftOrigin()).isEqualTo(FactOrigin.LLM);
        assertThat(a.draftMessage()).contains("Leo");
        assertThat(a.withDraft(chase.draftMessage(), chase.draftOrigin())).isEqualTo(chase);
    }

    @Test
    void draftNamingAnUninvolvedPersonIsRejected() {
        NextAction a = writer(new StubLlm().reply(drafts("Hi Luca Gray, please approve Leo's Orion Portal.")), true)
                .rewrite(leo, List.of(chase)).getFirst();
        assertThat(a.draftOrigin()).isEqualTo(FactOrigin.FALLBACK);
        assertThat(a.draftMessage()).isEqualTo(chase.draftMessage());
    }

    @Test
    void draftWithEmailAddressIsRejected() {
        NextAction a = writer(new StubLlm().reply(drafts("Hi, write to access@corp.example about Leo.")), true)
                .rewrite(leo, List.of(chase)).getFirst();
        assertThat(a.draftOrigin()).isEqualTo(FactOrigin.FALLBACK);
    }

    @Test
    void invalidJsonTwiceKeepsTemplates() {
        NextAction a = writer(new StubLlm().reply("nope", "still nope"), true).rewrite(leo, List.of(chase)).getFirst();
        assertThat(a.draftOrigin()).isEqualTo(FactOrigin.FALLBACK);
        assertThat(a.draftMessage()).isEqualTo(chase.draftMessage());
    }
}
