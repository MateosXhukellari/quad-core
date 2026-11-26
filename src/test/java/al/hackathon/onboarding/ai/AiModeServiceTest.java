package al.hackathon.onboarding.ai;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/** #12: the app runs OFFLINE without a key, LIVE with one, and the key is never part of the badge. */
class AiModeServiceTest {

    @Test
    void offlineWhenNoKey() {
        AiModeService m = new AiModeService(StubLlm.withMode("auto"), new MockEnvironment());
        assertThat(m.mode()).isEqualTo(AiMode.OFFLINE);
        assertThat(m.badge()).isEqualTo("AI: OFFLINE (fixtures)");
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
        assertThat(m.badge()).startsWith("AI: LIVE").doesNotContain("test-key-not-real");
        assertThat(m.reason()).doesNotContain("test-key-not-real");
    }

    @Test
    void offlineCanBeForcedEvenWithKey() {
        AiModeService m = new AiModeService(StubLlm.withMode("offline"),
                new MockEnvironment().withProperty("ANTHROPIC_API_KEY", "test-key-not-real"));
        assertThat(m.mode()).isEqualTo(AiMode.OFFLINE);
    }
}
