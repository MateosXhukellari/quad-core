package al.hackathon.onboarding.ai;

/** The only door to the LLM. Every call is traced (model, prompt version, latency, tokens). */
public interface LlmGateway {

    record LlmResult(String text, String promptVersion) {
    }

    /**
     * @throws LlmUnavailableException when offline or when the provider call fails (callers fall back)
     */
    LlmResult complete(String caseId, String agent, PromptLibrary.RenderedPrompt prompt);

    class LlmUnavailableException extends RuntimeException {
        public LlmUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
