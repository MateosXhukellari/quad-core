package al.hackathon.onboarding.ai;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * The LLM providers the copilot can run on. Exactly one is active, chosen with {@code app.ai.provider}
 * ({@code APP_AI_PROVIDER}); {@code spring.ai.model.chat} follows it, so Spring AI auto-configures only that provider's
 * {@code ChatModel}. Every agent talks to the provider through the same {@link LlmGateway}; prompts, guardrails,
 * fallbacks and traces do not depend on the provider.
 *
 * <p>{@code id} is the Spring AI selector value; {@code keyProperties} are checked in order to decide LIVE vs OFFLINE
 * (the key value itself is never logged or shown). {@link #OPENAI} also covers every OpenAI-compatible API (Groq,
 * OpenRouter, DeepSeek, Together, Azure AI Foundry, LM Studio, vLLM …) through {@code OPENAI_BASE_URL}.
 */
public enum AiProvider {

    ANTHROPIC("anthropic", "Anthropic", "spring.ai.anthropic.chat.model", "claude-sonnet-5-5",
            List.of("ANTHROPIC_API_KEY", "spring.ai.anthropic.api-key")),
    OPENAI("openai", "OpenAI / OpenAI-compatible", "spring.ai.openai.chat.model", "gpt-4.1-mini",
            List.of("OPENAI_API_KEY", "spring.ai.openai.api-key")),
    GOOGLE_GENAI("google-genai", "Google Gemini", "spring.ai.google.genai.chat.model", "gemini-2.5-flash",
            List.of("GEMINI_API_KEY", "GOOGLE_API_KEY", "spring.ai.google.genai.api-key")),
    MISTRAL("mistral", "Mistral AI", "spring.ai.mistralai.chat.model", "mistral-small-latest",
            List.of("MISTRAL_API_KEY", "spring.ai.mistralai.api-key")),
    /** Local models through Ollama: no key, LIVE whenever this provider is chosen (and the mode is not offline). */
    OLLAMA("ollama", "Ollama (local)", "spring.ai.ollama.chat.model", "llama3.1", List.of());

    /** Provider-independent key variable, used when the provider-specific one is not set. */
    public static final String GENERIC_KEY = "APP_AI_API_KEY";

    private final String id;
    private final String label;
    private final String modelProperty;
    private final String defaultModel;
    private final List<String> keyProperties;

    AiProvider(String id, String label, String modelProperty, String defaultModel, List<String> keyProperties) {
        this.id = id;
        this.label = label;
        this.modelProperty = modelProperty;
        this.defaultModel = defaultModel;
        this.keyProperties = keyProperties;
    }

    public String id() {
        return id;
    }

    public String label() {
        return label;
    }

    public String modelProperty() {
        return modelProperty;
    }

    public String defaultModel() {
        return defaultModel;
    }

    /** Where the key may come from, most specific first ({@link #GENERIC_KEY} last). Empty when no key is needed. */
    public List<String> keyProperties() {
        if (!needsKey()) {
            return keyProperties;
        }
        return java.util.stream.Stream.concat(keyProperties.stream(), java.util.stream.Stream.of(GENERIC_KEY)).toList();
    }

    public boolean needsKey() {
        return !keyProperties.isEmpty();
    }

    /** The env variable to tell people about (e.g. {@code OPENAI_API_KEY}). */
    public String keyVariable() {
        return needsKey() ? keyProperties.getFirst() : "(none)";
    }

    /**
     * @throws IllegalArgumentException with the list of valid ids, so a typo fails at start-up with a clear message
     */
    public static AiProvider from(String value) {
        String v = value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
        if (v.isEmpty()) {
            return ANTHROPIC;
        }
        return Arrays.stream(values())
                .filter(p -> p.id.equals(v) || p.name().equalsIgnoreCase(v.replace('-', '_'))
                        || ("gemini".equals(v) && p == GOOGLE_GENAI))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown app.ai.provider '" + value + "'. Use one of: "
                        + Arrays.stream(values()).map(AiProvider::id).collect(Collectors.joining(", "))));
    }
}
