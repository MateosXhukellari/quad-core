package al.hackathon.onboarding.ai;

import al.hackathon.onboarding.config.AppProperties;
import java.util.Locale;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Decides once, at start-up, which provider is used and whether the LLM is used at all (LIVE) or the pre-computed
 * fixtures are (OFFLINE). LIVE needs the chosen provider's key ({@link AiProvider#keyProperties()}); Ollama needs none.
 * The key itself is never logged or shown.
 */
@Component
public class AiModeService {

    static final String PLACEHOLDER_KEY = "offline-placeholder";
    private static final Logger log = LoggerFactory.getLogger(AiModeService.class);

    private final AiMode mode;
    private final String reason;
    private final AiProvider provider;
    private final String model;

    public AiModeService(AppProperties props, Environment env) {
        this.provider = AiProvider.from(props.ai().provider());
        String configured = props.ai().model();
        this.model = configured != null && !configured.isBlank() ? configured.strip()
                : env.getProperty(provider.modelProperty(), provider.defaultModel());
        String requested = props.ai().mode().toLowerCase(Locale.ROOT);
        Optional<String> keySource = keySource(provider, env);
        if ("offline".equals(requested)) {
            mode = AiMode.OFFLINE;
            reason = "forced by app.ai.mode=offline";
        } else if (!provider.needsKey()) {
            mode = AiMode.LIVE;
            reason = provider.label() + " needs no key";
        } else if (keySource.isPresent()) {
            mode = AiMode.LIVE;
            reason = keySource.get() + " found";
        } else {
            mode = AiMode.OFFLINE;
            reason = provider.keyVariable() + " (or " + AiProvider.GENERIC_KEY + ") not set — using pre-computed fixtures";
        }
        log.info("AI mode: {} ({}), provider {}, model {}", mode, reason, provider.id(), model);
    }

    /** The name of the first property/variable that holds a real key for the provider (never the key itself). */
    static Optional<String> keySource(AiProvider provider, Environment env) {
        for (String name : provider.keyProperties()) {
            String key = env.getProperty(name, "");
            if (!key.isBlank() && !PLACEHOLDER_KEY.equals(key)) {
                return Optional.of(name);
            }
        }
        return Optional.empty();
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

    public AiProvider provider() {
        return provider;
    }

    public String model() {
        return model;
    }

    public String badge() {
        return online() ? "AI: LIVE (" + provider.id() + " · " + model + ")" : "AI: OFFLINE (fixtures)";
    }
}
