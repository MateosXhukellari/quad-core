package al.hackathon.onboarding.ai;

/** Whether the LLM agents run. Decided once at start-up by {@link AiModeService}; shown as a badge in the UI. */
public enum AiMode {
    /** ANTHROPIC_API_KEY present: LLM agents run, with validation, retries and fallbacks. */
    LIVE,
    /** No key (or app.ai.mode=offline): fixtures + deterministic templates. The demo never needs the network. */
    OFFLINE
}
