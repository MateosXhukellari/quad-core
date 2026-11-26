package al.hackathon.onboarding.domain;

import java.time.Instant;

/** One AI call (or offline substitute) — shown in the per-case "AI trace" panel. */
public record LlmTrace(
        Instant at,
        String agent,
        String model,
        String promptVersion,
        long latencyMs,
        Integer inputTokens,
        Integer outputTokens,
        String outcome,
        String detail) {
}
