package al.hackathon.onboarding.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import al.hackathon.onboarding.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.env.MockEnvironment;

/** #12: the app runs OFFLINE without a key, LIVE with one, and the key is never part of the badge. Any provider. */
class AiModeServiceTest {

    private static AppProperties props(String mode, String provider, String model) {
        AppProperties d = AppProperties.defaults();
        return new AppProperties(d.referenceDate(), d.staleDays(), d.unansweredBusinessDays(),
                new AppProperties.Ai(mode, provider, model));
    }

    @Test
    void offlineWhenNoKey() {
        AiModeService m = new AiModeService(StubLlm.withMode("auto"), new MockEnvironment());
        assertThat(m.mode()).isEqualTo(AiMode.OFFLINE);
        assertThat(m.badge()).isEqualTo("AI: OFFLINE (fixtures)");
        assertThat(m.reason()).contains("ANTHROPIC_API_KEY");
    }

    @Test
    void placeholderKeyCountsAsNoKey() {
        AiModeService m = new AiModeService(StubLlm.withMode("auto"),
                new MockEnvironment().withProperty("spring.ai.anthropic.api-key", AiModeService.PLACEHOLDER_KEY));
        assertThat(m.online()).isFalse();
    }

    @Test
    void liveWhenKeyPresent() {
        AiModeService m = StubLlm.live();
        assertThat(m.mode()).isEqualTo(AiMode.LIVE);
        assertThat(m.provider()).isEqualTo(AiProvider.ANTHROPIC);
        assertThat(m.badge()).startsWith("AI: LIVE (anthropic · claude-sonnet-5-5)").doesNotContain("test-key-not-real");
        assertThat(m.reason()).doesNotContain("test-key-not-real");
    }

    @Test
    void offlineCanBeForcedEvenWithKey() {
        AiModeService m = new AiModeService(StubLlm.withMode("offline"),
                new MockEnvironment().withProperty("ANTHROPIC_API_KEY", "test-key-not-real"));
        assertThat(m.mode()).isEqualTo(AiMode.OFFLINE);
    }

    @ParameterizedTest
    @CsvSource({
            "openai,       OPENAI_API_KEY,  gpt-4.1-mini",
            "google-genai, GEMINI_API_KEY,  gemini-2.5-flash",
            "gemini,       GOOGLE_API_KEY,  gemini-2.5-flash",
            "mistral,      MISTRAL_API_KEY, mistral-small-latest",
            "OPENAI,       APP_AI_API_KEY,  gpt-4.1-mini"})
    void eachProviderGoesLiveWithItsOwnKey(String provider, String keyVar, String defaultModel) {
        AiModeService m = new AiModeService(props("auto", provider, ""),
                new MockEnvironment().withProperty(keyVar, "test-key-not-real"));
        assertThat(m.online()).isTrue();
        assertThat(m.model()).isEqualTo(defaultModel);
        assertThat(m.reason()).isEqualTo(keyVar + " found");
        assertThat(m.badge()).contains(m.provider().id()).doesNotContain("test-key-not-real");
    }

    @Test
    void anotherProvidersKeyDoesNotCount() {
        AiModeService m = new AiModeService(props("auto", "openai", ""),
                new MockEnvironment().withProperty("ANTHROPIC_API_KEY", "test-key-not-real"));
        assertThat(m.online()).isFalse();
        assertThat(m.reason()).contains("OPENAI_API_KEY");
    }

    @Test
    void ollamaNeedsNoKey() {
        AiModeService m = new AiModeService(props("auto", "ollama", ""), new MockEnvironment());
        assertThat(m.online()).isTrue();
        assertThat(m.model()).isEqualTo("llama3.1");
        assertThat(new AiModeService(props("offline", "ollama", ""), new MockEnvironment()).online()).isFalse();
    }

    @Test
    void modelComesFromOverrideThenProviderPropertyThenDefault() {
        MockEnvironment env = new MockEnvironment().withProperty("spring.ai.openai.chat.model", "llama-3.3-70b-versatile");
        assertThat(new AiModeService(props("auto", "openai", ""), env).model()).isEqualTo("llama-3.3-70b-versatile");
        assertThat(new AiModeService(props("auto", "openai", "gpt-4o"), env).model()).isEqualTo("gpt-4o");
    }

    @Test
    void unknownProviderFailsWithTheValidChoices() {
        assertThatThrownBy(() -> new AiModeService(props("auto", "skynet", ""), new MockEnvironment()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("anthropic, openai, google-genai, mistral, ollama");
    }
}
