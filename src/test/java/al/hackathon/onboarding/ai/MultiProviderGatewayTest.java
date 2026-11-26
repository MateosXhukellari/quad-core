package al.hackathon.onboarding.ai;

import static org.assertj.core.api.Assertions.assertThat;

import al.hackathon.onboarding.OnboardingCopilotApplication;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Multi-provider support: for each provider the whole app boots with exactly one {@link ChatModel} of the selected
 * provider, and a real {@link LlmGateway} call goes over HTTP to that provider's wire format (served here by a local
 * fake server, so no key and no network). The background warm-up is off ({@code app.warm-up=false}), so nothing
 * else calls the provider. Prompts, guardrails and traces are the same for every provider.
 */
class MultiProviderGatewayTest {

    static HttpServer fake;
    static final List<String> hits = new CopyOnWriteArrayList<>();

    static final String OPENAI = """
            {"id":"c1","object":"chat.completion","created":1,"model":"m","choices":[{"index":0,
             "message":{"role":"assistant","content":"pong"},"finish_reason":"stop"}],
             "usage":{"prompt_tokens":11,"completion_tokens":2,"total_tokens":13}}""";
    static final String ANTHROPIC = """
            {"id":"msg_1","type":"message","role":"assistant","model":"m","content":[{"type":"text","text":"pong"}],
             "stop_reason":"end_turn","stop_sequence":null,"usage":{"input_tokens":11,"output_tokens":2}}""";
    static final String OLLAMA = """
            {"model":"m","created_at":"2026-11-26T00:00:00Z","message":{"role":"assistant","content":"pong"},
             "done":true,"done_reason":"stop","prompt_eval_count":11,"eval_count":2}""";

    @BeforeAll
    static void startFakeProviders() throws IOException {
        fake = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        Map<String, String> bodies = Map.of(
                "/v1/chat/completions", OPENAI,   // OpenAI-compatible and Mistral
                "/v1/messages", ANTHROPIC,
                "/api/chat", OLLAMA);
        fake.createContext("/", ex -> {
            String path = ex.getRequestURI().getPath();
            ex.getRequestBody().readAllBytes();
            hits.add(path);
            String body = bodies.get(path);
            byte[] out = (body == null ? "{\"error\":\"unexpected path " + path + "\"}" : body).getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(body == null ? 404 : 200, out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        fake.start();
    }

    @AfterAll
    static void stop() {
        fake.stop(0);
    }

    private static ConfigurableApplicationContext boot(String... props) {
        return new SpringApplicationBuilder(OnboardingCopilotApplication.class)
                .web(WebApplicationType.NONE)
                .profiles("test")
                .run(java.util.stream.Stream.concat(
                        java.util.stream.Stream.of("app.ai.mode=auto", "app.warm-up=false", "spring.datasource.url=jdbc:h2:mem:multi-" + System.nanoTime()),
                        java.util.Arrays.stream(props)).map(p -> "--" + p).toArray(String[]::new));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "anthropic, spring.ai.anthropic.base-url, '',    /v1/messages,         AnthropicChatModel",
            "openai,    spring.ai.openai.base-url,    '/v1', /v1/chat/completions, OpenAiChatModel",
            "mistral,   spring.ai.mistralai.chat.base-url, '',    /v1/chat/completions, MistralAiChatModel",
            "ollama,    spring.ai.ollama.base-url,    '',    /api/chat,            OllamaChatModel"})
    void eachProviderAnswersThroughTheSameGateway(String provider, String baseUrlProperty, String suffix, String path,
                                                  String chatModel) {
        hits.clear();
        String base = "http://127.0.0.1:" + fake.getAddress().getPort() + suffix;
        try (var ctx = boot("app.ai.provider=" + provider, baseUrlProperty + "=" + base,
                "APP_AI_API_KEY=test-key-not-real", "spring.ai.openai.max-retries=0",
                "spring.ai.anthropic.max-retries=0")) {
            AiModeService mode = ctx.getBean(AiModeService.class);
            assertThat(mode.online()).isTrue();
            assertThat(mode.provider().id()).isEqualTo(provider);
            assertThat(ctx.getBeansOfType(ChatModel.class).values())
                    .singleElement().extracting(m -> m.getClass().getSimpleName()).isEqualTo(chatModel);

            var prompt = new PromptLibrary.RenderedPrompt("test", "test-v1", "system", "user");
            LlmGateway.LlmResult r = ctx.getBean(LlmGateway.class).complete("MULTI-PROVIDER", "test", prompt);

            assertThat(r.text()).isEqualTo("pong");
            assertThat(hits).containsExactly(path);
            var trace = ctx.getBean(TraceRecorder.class).tracesFor("MULTI-PROVIDER").getFirst();
            assertThat(trace.outcome()).isEqualTo("OK");
            assertThat(trace.model()).isEqualTo(mode.model());
        }
    }

    @Test
    void geminiBootsWithItsOwnChatModel() {
        try (var ctx = boot("app.ai.provider=google-genai", "GEMINI_API_KEY=test-key-not-real")) {
            assertThat(ctx.getBean(AiModeService.class).badge()).isEqualTo("AI: LIVE (google-genai · gemini-2.5-flash)");
            assertThat(ctx.getBeansOfType(ChatModel.class).values())
                    .singleElement().extracting(m -> m.getClass().getSimpleName()).isEqualTo("GoogleGenAiChatModel");
        }
    }

    @Test
    void withoutAKeyEveryProviderStillBootsOffline() {
        // key variables are blanked so a key in the developer's own environment does not count
        for (String provider : List.of("anthropic", "openai", "google-genai", "mistral")) {
            try (var ctx = boot("app.ai.provider=" + provider, "ANTHROPIC_API_KEY=", "OPENAI_API_KEY=", "GEMINI_API_KEY=",
                    "GOOGLE_API_KEY=", "MISTRAL_API_KEY=", "APP_AI_API_KEY=")) {
                assertThat(ctx.getBean(AiModeService.class).online()).as(provider).isFalse();
            }
        }
    }
}
