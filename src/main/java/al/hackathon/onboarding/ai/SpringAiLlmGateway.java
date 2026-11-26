package al.hackathon.onboarding.ai;

import al.hackathon.onboarding.domain.LlmTrace;
import java.time.Instant;
import java.util.Locale;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Spring AI {@link ChatClient} implementation, provider-neutral: the {@code ChatClient.Builder} wraps whichever
 * {@code ChatModel} {@link AiProvider} selected (Anthropic, OpenAI-compatible, Gemini, Mistral, Ollama). In OFFLINE
 * mode it refuses every call.
 * Calls go through {@link LlmConcurrencyLimiter} (#31); provider retries for 429/5xx are configured per provider (e.g.
 * {@code spring.ai.anthropic.max-retries}). A call that still fails on a rate limit is traced as {@code RATE_LIMITED}.
 */
@Component
public class SpringAiLlmGateway implements LlmGateway {

    static final long QUEUE_NOTE_MS = 100;

    private final AiModeService mode;
    private final TraceRecorder traces;
    private final ObjectProvider<ChatClient.Builder> builderProvider;
    private final LlmConcurrencyLimiter limiter;
    private volatile ChatClient client;

    @Autowired
    public SpringAiLlmGateway(AiModeService mode, TraceRecorder traces, ObjectProvider<ChatClient.Builder> builderProvider,
                               LlmConcurrencyLimiter limiter) {
        this.mode = mode;
        this.traces = traces;
        this.builderProvider = builderProvider;
        this.limiter = limiter;
    }

    public SpringAiLlmGateway(AiModeService mode, TraceRecorder traces, ObjectProvider<ChatClient.Builder> builderProvider) {
        this(mode, traces, builderProvider, new LlmConcurrencyLimiter(3));
    }

    private ChatClient client() {
        if (client == null) {
            ChatClient.Builder builder = builderProvider == null ? null : builderProvider.getIfAvailable();
            if (builder == null) {
                throw new LlmUnavailableException("No ChatClient configured", null);
            }
            client = builder.build();
        }
        return client;
    }

    @Override
    public LlmResult complete(String caseId, String agent, PromptLibrary.RenderedPrompt prompt) {
        if (!mode.online()) {
            throw new LlmUnavailableException("AI offline", null);
        }
        long requested = System.nanoTime();
        return limiter.call(() -> callProvider(caseId, agent, prompt, requested)).value();
    }

    private LlmResult callProvider(String caseId, String agent, PromptLibrary.RenderedPrompt prompt, long requested) {
        long start = System.nanoTime();
        long queuedMs = (start - requested) / 1_000_000;
        String queueNote = queuedMs >= QUEUE_NOTE_MS ? "queued " + queuedMs + " ms for a slot" : null;
        try {
            ChatResponse response = client().prompt()
                    .system(prompt.system())
                    .user(prompt.user())
                    .call()
                    .chatResponse();
            long ms = (System.nanoTime() - start) / 1_000_000;
            String text = response == null || response.getResult() == null ? "" : response.getResult().getOutput().getText();
            Usage usage = response == null ? null : response.getMetadata().getUsage();
            traces.record(caseId, new LlmTrace(Instant.now(), agent, mode.model(), prompt.version(), ms,
                    usage == null ? null : usage.getPromptTokens(),
                    usage == null ? null : usage.getCompletionTokens(), "OK", queueNote));
            return new LlmResult(text == null ? "" : text, prompt.version());
        } catch (RuntimeException e) {
            long ms = (System.nanoTime() - start) / 1_000_000;
            traces.record(caseId, new LlmTrace(Instant.now(), agent, mode.model(), prompt.version(), ms, null, null,
                    isRateLimit(e) ? "RATE_LIMITED" : "ERROR", e.getClass().getSimpleName() + ": " + abbreviate(e.getMessage())));
            throw new LlmUnavailableException("LLM call failed: " + e.getMessage(), e);
        }
    }

    /** True when the provider rejected the call for rate limiting (HTTP 429), after its own retries. */
    static boolean isRateLimit(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            String name = t.getClass().getSimpleName().toLowerCase(Locale.ROOT);
            String msg = String.valueOf(t.getMessage()).toLowerCase(Locale.ROOT);
            if (name.contains("ratelimit") || msg.contains("429") || msg.contains("rate_limit") || msg.contains("rate limit")) {
                return true;
            }
        }
        return false;
    }

    private static String abbreviate(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > 160 ? s.substring(0, 160) + "…" : s;
    }
}
