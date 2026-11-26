package al.hackathon.onboarding.ai;

import static org.assertj.core.api.Assertions.assertThat;

import al.hackathon.onboarding.TestFixtures;
import al.hackathon.onboarding.domain.Confidence;
import al.hackathon.onboarding.domain.EvidenceItem;
import al.hackathon.onboarding.domain.Fact;
import al.hackathon.onboarding.domain.FactOrigin;
import al.hackathon.onboarding.domain.LlmTrace;
import al.hackathon.onboarding.extraction.ExtractionResult;
import al.hackathon.onboarding.extraction.FactValidator;
import al.hackathon.onboarding.extraction.FixtureEvidenceExtractor;
import al.hackathon.onboarding.extraction.LlmEvidenceExtractor;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * #14 / #16: guardrails on the Evidence Extractor. LLM output is schema-checked, every quote must be a verbatim
 * substring of the evidence, credentials are refused, invalid output is retried once and then replaced by the
 * fixture (confidence LOW, origin FALLBACK), and every step is traced.
 */
class AiGuardrailsTest {

    static final String VALID = """
            {"facts":[{"employeeCase":"ONB-002","factType":"ACCESS_STATE","subject":"Orion Portal",
              "value":"AWAITING_APPROVAL","sourceRole":"ACCESS_SUPPORT","date":"2026-10-14",
              "quote":"Orion Portal is still awaiting application-owner approval.","evidenceId":"EV-02","confidence":"HIGH"}]}
            """;
    static final String FABRICATED_QUOTE = VALID.replace("is still awaiting application-owner approval.", "was approved yesterday.");
    static final String BAD_ENUM = VALID.replace("\"ACCESS_STATE\"", "\"VIBES\"");
    static final String CREDENTIAL = VALID.replace("\"subject\":\"Orion Portal\"", "\"subject\":\"password: hunter2\"");
    static final String WRONG_CASE = VALID.replace("\"employeeCase\":\"ONB-002\"", "\"employeeCase\":\"ONB-005\"");

    private StubLlm llm;
    private TraceRecorder traces;
    private LlmEvidenceExtractor extractor;
    private EvidenceItem ev02;

    @BeforeEach
    void setUp() {
        llm = new StubLlm();
        traces = new TraceRecorder();
        FactValidator validator = new FactValidator();
        extractor = new LlmEvidenceExtractor(llm, new PromptLibrary(), validator,
                new FixtureEvidenceExtractor(TestFixtures.INGESTION, validator), traces);
        ev02 = TestFixtures.INGESTION.allEvidence().stream().filter(e -> e.id().equals("EV-02")).findFirst().orElseThrow();
    }

    @Test
    void validOutputIsAcceptedFirstTime() {
        llm.reply("```json\n" + VALID + "\n```");
        ExtractionResult r = extractor.extract(ev02);
        assertThat(r.origin()).isEqualTo(FactOrigin.LLM);
        assertThat(r.facts()).singleElement().satisfies(f -> {
            assertThat(f.value()).isEqualTo("AWAITING_APPROVAL");
            assertThat(f.origin()).isEqualTo(FactOrigin.LLM);
        });
        assertThat(llm.calls).isEqualTo(1);
    }

    @Test
    void fabricatedQuoteIsRejectedThenRetrySucceeds() {
        llm.reply(FABRICATED_QUOTE, VALID);
        ExtractionResult r = extractor.extract(ev02);
        assertThat(r.origin()).isEqualTo(FactOrigin.LLM);
        assertThat(r.warnings()).anyMatch(w -> w.contains("not a verbatim substring"));
        assertThat(llm.calls).isEqualTo(2);
        assertThat(outcomes()).contains("INVALID_RETRY");
    }

    @Test
    void invalidJsonTwiceFallsBackToFixtureWithLowConfidence() {
        llm.reply("not json at all", "{\"facts\": [ broken");
        ExtractionResult r = extractor.extract(ev02);
        assertThat(r.origin()).isEqualTo(FactOrigin.FALLBACK);
        assertThat(r.facts()).isNotEmpty().allSatisfy(f -> {
            assertThat(f.confidence()).isEqualTo(Confidence.LOW);
            assertThat(f.origin()).isEqualTo(FactOrigin.FALLBACK);
            assertThat(ev02.body()).contains(f.quote());
        });
        assertThat(llm.calls).isEqualTo(2);
        assertThat(outcomes()).containsSubsequence("INVALID_RETRY", "INVALID", "FALLBACK");
    }

    @Test
    void schemaViolationsAreRejected() {
        llm.reply(BAD_ENUM, WRONG_CASE);
        ExtractionResult r = extractor.extract(ev02);
        assertThat(r.origin()).isEqualTo(FactOrigin.FALLBACK);
        assertThat(r.warnings()).anyMatch(w -> w.contains("factType")).anyMatch(w -> w.contains("employeeCase must be ONB-002"));
    }

    @Test
    void credentialsAreNeverAccepted() {
        llm.reply(CREDENTIAL, CREDENTIAL);
        ExtractionResult r = extractor.extract(ev02);
        assertThat(r.origin()).isEqualTo(FactOrigin.FALLBACK);
        assertThat(r.facts()).extracting(Fact::subject).noneMatch(s -> s.contains("hunter2"));
        assertThat(r.warnings()).anyMatch(w -> w.contains("credential"));
    }

    @Test
    void providerFailureFallsBackWithoutRetryLoop() {
        llm.reply(StubLlm.FAIL);
        ExtractionResult r = extractor.extract(ev02);
        assertThat(r.origin()).isEqualTo(FactOrigin.FALLBACK);
        assertThat(llm.calls).isEqualTo(1);
        assertThat(r.warnings()).anyMatch(w -> w.startsWith("LLM unavailable"));
    }

    @Test
    void verbatimQuoteLongerThan25WordsIsStillRejected() {
        EvidenceItem ev06 = TestFixtures.INGESTION.allEvidence().stream().filter(e -> e.id().equals("EV-06")).findFirst().orElseThrow();
        String wholeBody = ev06.body().strip();
        assertThat(wholeBody.split("\\s+").length).isGreaterThan(FactValidator.MAX_QUOTE_WORDS);
        Fact f = new Fact("EV-06", "ONB-010", al.hackathon.onboarding.domain.FactType.READINESS_CLAIM, "Technical readiness",
                "READY_WITH_SUPPORT", al.hackathon.onboarding.domain.SourceRole.EMPLOYEE, java.time.LocalDate.of(2026, 10, 14),
                wholeBody, Confidence.MEDIUM, FactOrigin.LLM);
        assertThat(new FactValidator().validate(f, ev06)).anyMatch(e -> e.contains("exceeds 25 words"));
    }

    @Test
    void gatewayRefusesEveryCallWhenOffline() {
        AnthropicLlmGateway gw = new AnthropicLlmGateway(StubLlm.offline(), traces, null);
        var prompt = new PromptLibrary.RenderedPrompt("x", "v", "s", "u");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> gw.complete("ONB-002", "test", prompt))
                .isInstanceOf(LlmGateway.LlmUnavailableException.class);
    }

    private List<String> outcomes() {
        return traces.tracesFor("ONB-002").stream().map(LlmTrace::outcome).toList();
    }
}
