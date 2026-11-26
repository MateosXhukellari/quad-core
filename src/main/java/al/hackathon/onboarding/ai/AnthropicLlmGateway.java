package al.hackathon.onboarding.ai;

import al.hackathon.onboarding.domain.LlmTrace;
import java.time.Instant;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/** Spring AI {@link ChatClient} (Anthropic) implementation. In OFFLINE mode it refuses every call. */
@Component
public class AnthropicLlmGateway implements LlmGateway {

    private final AiModeService mode;
    private final TraceRecorder traces;
    private final ObjectProvider<ChatClient.Builder> builderProvider;
    private volatile ChatClient client;

    public AnthropicLlmGateway(AiModeService mode, TraceRecorder traces, ObjectProvider<ChatClient.Builder> builderProvider) {
        this.mode = mode;
        this.traces = traces;
        this.builderProvider = builderProvider;
    }

    private ChatClient client() {
        if (client == null) {
            ChatClient.Builder builder = builderProvider.getIfAvailable();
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
        long start = System.nanoTime();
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
                    usage == null ? null : usage.getCompletionTokens(), "OK", null));
            return new LlmResult(text == null ? "" : text, prompt.version());
        } catch (RuntimeException e) {
            long ms = (System.nanoTime() - start) / 1_000_000;
            traces.record(caseId, new LlmTrace(Instant.now(), agent, mode.model(), prompt.version(), ms, null, null,
                    "ERROR", e.getClass().getSimpleName() + ": " + abbreviate(e.getMessage())));
            throw new LlmUnavailableException("LLM call failed: " + e.getMessage(), e);
        }
    }

    private static String abbreviate(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > 160 ? s.substring(0, 160) + "…" : s;
    }
}
