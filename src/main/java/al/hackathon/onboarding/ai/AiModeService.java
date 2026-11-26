package al.hackathon.onboarding.ai;

import al.hackathon.onboarding.config.AppProperties;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** Decides once, at start-up, whether the LLM is used. The key itself is never logged or shown. */
@Component
public class AiModeService {

    static final String PLACEHOLDER_KEY = "offline-placeholder";
    private static final Logger log = LoggerFactory.getLogger(AiModeService.class);

    private final AiMode mode;
    private final String reason;
    private final String model;

    public AiModeService(AppProperties props, Environment env) {
        this.model = props.ai().model();
        String key = env.getProperty("ANTHROPIC_API_KEY", env.getProperty("spring.ai.anthropic.api-key", ""));
        boolean hasKey = !key.isBlank() && !PLACEHOLDER_KEY.equals(key);
        String requested = props.ai().mode().toLowerCase(Locale.ROOT);
        if ("offline".equals(requested)) {
            mode = AiMode.OFFLINE;
            reason = "forced by app.ai.mode=offline";
        } else if (hasKey) {
            mode = AiMode.LIVE;
            reason = "ANTHROPIC_API_KEY found";
        } else {
            mode = AiMode.OFFLINE;
            reason = "ANTHROPIC_API_KEY not set — using pre-computed fixtures";
        }
        log.info("AI mode: {} ({}), model {}", mode, reason, model);
    }

    public AiMode mode() {
        return mode;
    }

    public boolean online() {
        return mode == AiMode.LIVE;
    }

    public String reason() {
        return reason;
    }

    public String model() {
        return model;
    }

    public String badge() {
        return online() ? "AI: LIVE (" + model + ")" : "AI: OFFLINE (fixtures)";
    }
}
