package al.hackathon.onboarding.domain;

/** Where a piece of AI-assisted output came from. Shown in the UI next to every fact / text. */
public enum FactOrigin {
    /** Produced by the LLM and validated. */
    LLM,
    /** Pre-computed, hand-written fixture (OFFLINE mode). */
    FIXTURE,
    /** LLM output was invalid twice (or the call failed); deterministic fallback used, confidence LOW. */
    FALLBACK,
    /** Derived deterministically from the tracker row. */
    TRACKER,
    /** Deterministic rule / template. */
    RULE,
    /** Entered by a logged-in person in the app (e.g. the Technical Lead's technical validation, #24). */
    HUMAN,
    /** Structured input a stakeholder entered in their role dashboard (#60); no LLM involved. */
    HUMAN_INPUT
}
