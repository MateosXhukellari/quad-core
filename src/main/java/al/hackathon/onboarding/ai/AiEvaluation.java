package al.hackathon.onboarding.ai;

import al.hackathon.onboarding.domain.LlmTrace;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Per-agent evaluation of LLM output, computed from the AI trace (#31): how many calls succeeded, how many outputs
 * were rejected and retried, how many fell back to fixtures/templates, how many hit rate limits, plus latency and
 * tokens. Served at {@code GET /api/ai/evaluation}; the markdown table goes into SPEC.md → Evaluation.
 */
@Component
public class AiEvaluation {

    public record AgentStats(String agent, int providerCalls, int ok, int invalidRetried, int invalidTwice,
                             int fallbacks, int partialFallbacks, int rateLimited, int errors, int offline,
                             long avgLatencyMs, long maxLatencyMs, long inputTokens, long outputTokens) {
    }

    public record Summary(String mode, String model, int maxConcurrent, int peakConcurrent, List<AgentStats> agents) {
    }

    private final TraceRecorder traces;
    private final AiModeService mode;
    private final LlmConcurrencyLimiter limiter;

    public AiEvaluation(TraceRecorder traces, AiModeService mode, LlmConcurrencyLimiter limiter) {
        this.traces = traces;
        this.mode = mode;
        this.limiter = limiter;
    }

    public Summary summary() {
        return new Summary(mode.mode().name(), mode.model(), limiter.maxConcurrent(), limiter.peakConcurrent(),
                stats(traces.all()));
    }

    static List<AgentStats> stats(Collection<LlmTrace> all) {
        Map<String, List<LlmTrace>> byAgent = all.stream()
                .collect(Collectors.groupingBy(LlmTrace::agent, TreeMap::new, Collectors.toList()));
        return byAgent.entrySet().stream().map(e -> {
            List<LlmTrace> t = e.getValue();
            List<LlmTrace> provider = t.stream().filter(x -> isProviderCall(x.outcome())).toList();
            return new AgentStats(e.getKey(), provider.size(),
                    count(t, "OK"), count(t, "INVALID_RETRY"), count(t, "INVALID"), count(t, "FALLBACK"),
                    count(t, "PARTIAL_FALLBACK"), count(t, "RATE_LIMITED"), count(t, "ERROR"), count(t, "OFFLINE"),
                    Math.round(provider.stream().mapToLong(LlmTrace::latencyMs).average().orElse(0)),
                    provider.stream().mapToLong(LlmTrace::latencyMs).max().orElse(0),
                    provider.stream().map(LlmTrace::inputTokens).filter(Objects::nonNull).mapToLong(Integer::longValue).sum(),
                    provider.stream().map(LlmTrace::outputTokens).filter(Objects::nonNull).mapToLong(Integer::longValue).sum());
        }).toList();
    }

    private static boolean isProviderCall(String outcome) {
        return "OK".equals(outcome) || "ERROR".equals(outcome) || "RATE_LIMITED".equals(outcome);
    }

    private static int count(List<LlmTrace> t, String outcome) {
        return (int) t.stream().filter(x -> outcome.equals(x.outcome())).count();
    }

    /** Markdown table for SPEC.md → Evaluation. */
    public String markdown() {
        Summary s = summary();
        StringBuilder sb = new StringBuilder();
        sb.append("Mode ").append(s.mode()).append(", model `").append(s.model()).append("`, concurrency cap ")
                .append(s.maxConcurrent()).append(" (peak observed ").append(s.peakConcurrent()).append(")\n\n");
        sb.append("| Agent | Provider calls | OK | Rejected → retried | Rejected twice | Fallbacks | Rate-limited | Errors | Avg / max latency | Tokens in / out |\n");
        sb.append("|---|---|---|---|---|---|---|---|---|---|\n");
        for (AgentStats a : s.agents()) {
            sb.append("| ").append(a.agent()).append(" | ").append(a.providerCalls()).append(" | ").append(a.ok())
                    .append(" | ").append(a.invalidRetried()).append(" | ").append(a.invalidTwice())
                    .append(" | ").append(a.fallbacks() + a.partialFallbacks()).append(" | ").append(a.rateLimited())
                    .append(" | ").append(a.errors()).append(" | ").append(a.avgLatencyMs()).append(" / ")
                    .append(a.maxLatencyMs()).append(" ms | ").append(a.inputTokens()).append(" / ")
                    .append(a.outputTokens()).append(" |\n");
        }
        return sb.toString();
    }
}
