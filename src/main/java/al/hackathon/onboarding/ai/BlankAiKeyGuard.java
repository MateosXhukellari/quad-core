package al.hackathon.onboarding.ai;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * A key variable that is set but empty ({@code GEMINI_API_KEY=} in a .env or compose file) bypasses the
 * {@code offline-placeholder} default in application.properties, and some providers (Gemini) then refuse to start.
 * This treats a blank key exactly like a missing one: the placeholder is used and the app starts OFFLINE.
 */
public class BlankAiKeyGuard implements EnvironmentPostProcessor {

    static final List<String> KEY_PROPERTIES = List.of("spring.ai.anthropic.api-key", "spring.ai.openai.api-key",
            "spring.ai.google.genai.api-key", "spring.ai.mistralai.api-key");

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment env, SpringApplication application) {
        Map<String, Object> fixed = new HashMap<>();
        for (String name : KEY_PROPERTIES) {
            String value = env.getProperty(name);
            if (value != null && value.isBlank()) {
                fixed.put(name, AiModeService.PLACEHOLDER_KEY);
            }
        }
        if (!fixed.isEmpty()) {
            env.getPropertySources().addFirst(new MapPropertySource("blankAiKeyGuard", fixed));
        }
    }
}
