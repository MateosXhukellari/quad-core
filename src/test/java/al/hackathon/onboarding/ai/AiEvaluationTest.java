package al.hackathon.onboarding.ai;

import static org.assertj.core.api.Assertions.assertThat;

import al.hackathon.onboarding.domain.LlmTrace;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** #31: the evaluation table counts passes, retries, fallbacks and rate limits per agent from the AI trace. */
class AiEvaluationTest {

    private static LlmTrace t(String agent, String outcome, long ms, Integer in, Integer out) {
        return new LlmTrace(Instant.now(), agent, "m", "v", ms, in, out, outcome, null);
    }

    @Test
    void countsOutcomesLatencyAndTokensPerAgent() {
        TraceRecorder traces = new TraceRecorder();
        traces.record("ONB-002", t("EvidenceExtractor", "OK", 800, 1000, 200));
        traces.record("ONB-002", t("EvidenceExtractor", "INVALID_RETRY", 0, null, null));
        traces.record("ONB-002", t("EvidenceExtractor", "OK", 1200, 1100, 250));
        traces.record("ONB-005", t("EvidenceExtractor", "RATE_LIMITED", 50, null, null));
        traces.record("ONB-005", t("EvidenceExtractor", "FALLBACK", 0, null, null));
        traces.record("ONB-005", t("ConflictResolver.explain", "OK", 600, 500, 90));

        AiEvaluation eval = new AiEvaluation(traces, StubLlm.live(), new LlmConcurrencyLimiter(3));
        var agents = eval.summary().agents();

        assertThat(agents).extracting(AiEvaluation.AgentStats::agent)
                .containsExactly("ConflictResolver.explain", "EvidenceExtractor");
        AiEvaluation.AgentStats ex = agents.get(1);
        assertThat(ex.providerCalls()).isEqualTo(3);
        assertThat(ex.ok()).isEqualTo(2);
        assertThat(ex.invalidRetried()).isEqualTo(1);
        assertThat(ex.rateLimited()).isEqualTo(1);
        assertThat(ex.fallbacks()).isEqualTo(1);
        assertThat(ex.inputTokens()).isEqualTo(2100);
        assertThat(ex.outputTokens()).isEqualTo(450);
        assertThat(ex.maxLatencyMs()).isEqualTo(1200);
        assertThat(eval.markdown()).contains("| EvidenceExtractor | 3 | 2 | 1 | 0 | 1 | 1 | 0 |");
    }

    @Test
    void recognisesRateLimitErrors() {
        assertThat(AnthropicLlmGateway.isRateLimit(new RuntimeException("wrapped", new RuntimeException("429 Too Many Requests")))).isTrue();
        assertThat(AnthropicLlmGateway.isRateLimit(new RuntimeException("rate_limit_error: slow down"))).isTrue();
        assertThat(AnthropicLlmGateway.isRateLimit(new RuntimeException("500 overloaded"))).isFalse();
    }
}
