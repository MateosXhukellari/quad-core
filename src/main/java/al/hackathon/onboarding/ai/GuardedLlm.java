package al.hackathon.onboarding.ai;

import al.hackathon.onboarding.domain.FactOrigin;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Shared "LLM writes, code checks" helper for free-text agents (conflict explanation, readiness rationale).
 * OFFLINE → deterministic template (origin RULE). ONLINE → LLM; invalid output is retried once, then the
 * template is used (origin FALLBACK).
 */
@Component
public class GuardedLlm {

    public record TextResult(String text, FactOrigin origin) {
    }

    private static final Pattern CITATION = Pattern.compile("\\[((?:EV|TRK)-[A-Z0-9-]+)]");
    private static final Pattern CREDENTIAL = Pattern.compile("(?i)(password|passwd|api[ _-]?key|token|secret)\\s*[:=]");
    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+\\.[\\w.]+");

    private final AiModeService mode;
    private final LlmGateway gateway;
    private final PromptLibrary prompts;
    private final TraceRecorder traces;

    public GuardedLlm(AiModeService mode, LlmGateway gateway, PromptLibrary prompts, TraceRecorder traces) {
        this.mode = mode;
        this.gateway = gateway;
        this.prompts = prompts;
        this.traces = traces;
    }

    public TextResult text(String caseId, String agent, String promptName, Map<String, String> vars,
                           Function<String, List<String>> validator, Supplier<String> template) {
        if (!mode.online()) {
            traces.offline(caseId, agent, "Deterministic template (" + promptName + ")");
            return new TextResult(template.get(), FactOrigin.RULE);
        }
        PromptLibrary.RenderedPrompt prompt = prompts.render(promptName, vars);
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                String text = gateway.complete(caseId, agent, prompt).text().strip();
                List<String> errors = validator.apply(text);
                if (errors.isEmpty()) {
                    return new TextResult(text, FactOrigin.LLM);
                }
                traces.note(caseId, agent, prompt.version(), attempt == 1 ? "INVALID_RETRY" : "INVALID", String.join("; ", errors));
            } catch (LlmGateway.LlmUnavailableException e) {
                break;
            }
        }
        traces.note(caseId, agent, prompt.version(), "FALLBACK", "Deterministic template used");
        return new TextResult(template.get(), FactOrigin.FALLBACK);
    }

    /**
     * Basic checks for explanatory text: not empty, within the word limit, cites at least one allowed evidence id,
     * cites nothing else, and contains no credentials or e-mail addresses.
     */
    public static List<String> checkExplanation(String text, int maxWords, Set<String> allowedEvidenceIds) {
        List<String> errors = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return List.of("empty output");
        }
        int words = text.strip().split("\\s+").length;
        if (words > maxWords) errors.add("too long (" + words + " words > " + maxWords + ")");
        if (text.toLowerCase().contains("insufficient evidence") && words < 6) errors.add("model declined");
        Matcher m = CITATION.matcher(text);
        int cited = 0;
        while (m.find()) {
            cited++;
            if (!allowedEvidenceIds.contains(m.group(1))) errors.add("cites unknown evidence " + m.group(1));
        }
        if (cited == 0) errors.add("no evidence citation like [EV-03]");
        if (CREDENTIAL.matcher(text).find()) errors.add("contains credential-like text");
        if (EMAIL.matcher(text).find()) errors.add("contains an e-mail address");
        return errors;
    }
}
