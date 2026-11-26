package al.hackathon.onboarding.ai;

import al.hackathon.onboarding.config.AppProperties;
import java.util.ArrayDeque;
import java.util.Deque;
import org.springframework.mock.env.MockEnvironment;

/** Test helpers: a scripted LLM gateway and LIVE / OFFLINE mode services. No network, no key. */
public final class StubLlm implements LlmGateway {

    /** Marker reply: the gateway throws {@link LlmUnavailableException} instead of answering. */
    public static final String FAIL = "<<fail>>";

    private final Deque<String> replies = new ArrayDeque<>();
    public int calls;

    public StubLlm reply(String... texts) {
        for (String t : texts) {
            replies.add(t);
        }
        return this;
    }

    @Override
    public LlmResult complete(String caseId, String agent, PromptLibrary.RenderedPrompt prompt) {
        calls++;
        String next = replies.isEmpty() ? FAIL : replies.poll();
        if (FAIL.equals(next)) {
            throw new LlmUnavailableException("stubbed failure", null);
        }
        return new LlmResult(next, prompt.version());
    }

    public static AiModeService live() {
        return new AiModeService(withMode("auto"),
                new MockEnvironment().withProperty("ANTHROPIC_API_KEY", "test-key-not-real"));
    }

    public static AppProperties withMode(String mode) {
        AppProperties d = AppProperties.defaults();
        return new AppProperties(d.referenceDate(), d.staleDays(), d.unansweredBusinessDays(),
                new AppProperties.Ai(mode, d.ai().provider(), d.ai().model()));
    }

    public static AiModeService offline() {
        return new AiModeService(AppProperties.defaults(), new MockEnvironment());
    }
}
