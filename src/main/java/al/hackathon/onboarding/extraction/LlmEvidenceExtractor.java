package al.hackathon.onboarding.extraction;

import al.hackathon.onboarding.ai.JsonOutput;
import al.hackathon.onboarding.ai.LlmGateway;
import al.hackathon.onboarding.ai.PromptLibrary;
import al.hackathon.onboarding.ai.TraceRecorder;
import al.hackathon.onboarding.config.Json;
import al.hackathon.onboarding.domain.Confidence;
import al.hackathon.onboarding.domain.EvidenceItem;
import al.hackathon.onboarding.domain.Fact;
import al.hackathon.onboarding.domain.FactOrigin;
import al.hackathon.onboarding.domain.FactType;
import al.hackathon.onboarding.domain.SourceRole;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * ONLINE implementation. Asks the LLM for JSON facts, validates every fact (schema, verbatim quote, no credentials),
 * retries ONCE with the validation errors as feedback, then falls back to the deterministic fixture with
 * confidence LOW and origin FALLBACK.
 */
@Component
public class LlmEvidenceExtractor implements EvidenceExtractor {

    public static final String AGENT = "EvidenceExtractor";
    /** Versioned prompt file: {@code prompts/extractor.v1.st}. */
    public static final String PROMPT = "extractor.v1";
    static final int MAX_ATTEMPTS = 2;

    /** Raw LLM shape — strings only, so a bad enum becomes a validation error instead of a parse crash. */
    record RawFact(String employeeCase, String factType, String subject, String value, String sourceRole,
                   String date, String quote, String evidenceId, String confidence) {
    }

    record RawOutput(List<RawFact> facts) {
    }

    private final LlmGateway gateway;
    private final PromptLibrary prompts;
    private final FactValidator validator;
    private final FixtureEvidenceExtractor fallback;
    private final TraceRecorder traces;
    private final String schema;

    public LlmEvidenceExtractor(LlmGateway gateway, PromptLibrary prompts, FactValidator validator,
                                FixtureEvidenceExtractor fallback, TraceRecorder traces) {
        this.gateway = gateway;
        this.prompts = prompts;
        this.validator = validator;
        this.fallback = fallback;
        this.traces = traces;
        try {
            this.schema = new ClassPathResource("schemas/fact.schema.json").getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public ExtractionResult extract(EvidenceItem item) {
        String caseId = item.employeeCase();
        String feedback = "none";
        List<String> warnings = new ArrayList<>();
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            PromptLibrary.RenderedPrompt prompt = prompts.render(PROMPT, Map.of(
                    "schema", schema,
                    "evidence_id", item.id(),
                    "employee_case", String.valueOf(item.employeeCase()),
                    "evidence_type", item.type().name(),
                    "evidence_date", item.date().toString(),
                    "from_role", item.fromRole().name(),
                    "to_role", item.toRole().name(),
                    "title", String.valueOf(item.title()),
                    "body", item.body(),
                    "feedback", feedback));
            LlmGateway.LlmResult result;
            try {
                result = gateway.complete(caseId, AGENT, prompt);
            } catch (LlmGateway.LlmUnavailableException e) {
                warnings.add("LLM unavailable: " + e.getMessage());
                break;
            }
            ParseOutcome outcome = parse(result.text(), item);
            if (outcome.errors().isEmpty()) {
                return new ExtractionResult(item.id(), outcome.facts(), FactOrigin.LLM, warnings);
            }
            warnings.addAll(outcome.errors());
            traces.note(caseId, AGENT, prompt.version(), attempt < MAX_ATTEMPTS ? "INVALID_RETRY" : "INVALID",
                    String.join("; ", outcome.errors()));
            feedback = "Your previous answer was rejected by the validator: " + String.join("; ", outcome.errors())
                    + ". Return corrected JSON only.";
        }
        List<Fact> fb = fallback.factsFor(item.id()).stream().map(Fact::asFallback).toList();
        traces.note(caseId, AGENT, "fixture", "FALLBACK", "Used deterministic fixture for " + item.id() + " (confidence LOW)");
        return new ExtractionResult(item.id(), fb, FactOrigin.FALLBACK, warnings);
    }

    record ParseOutcome(List<Fact> facts, List<String> errors) {
    }

    /** Parses and validates LLM output. Package-private for the schema-validation test. */
    ParseOutcome parse(String text, EvidenceItem item) {
        RawOutput raw;
        try {
            String json = JsonOutput.extract(text);
            raw = json.startsWith("[")
                    ? new RawOutput(List.of(Json.MAPPER.readValue(json, RawFact[].class)))
                    : Json.MAPPER.readValue(json, RawOutput.class);
        } catch (RuntimeException e) {
            return new ParseOutcome(List.of(), List.of("output is not valid JSON matching the schema"));
        }
        if (raw == null || raw.facts() == null) {
            return new ParseOutcome(List.of(), List.of("missing 'facts' array"));
        }
        List<Fact> facts = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        for (RawFact r : raw.facts()) {
            Fact f = toFact(r, errors);
            errors.addAll(validator.validate(f, item));
            facts.add(f);
        }
        return new ParseOutcome(errors.isEmpty() ? facts : List.of(), errors);
    }

    static Fact toFact(RawFact r, List<String> errors) {
        return new Fact(r.evidenceId(), r.employeeCase(), enumOrNull(FactType.class, r.factType()), r.subject(),
                r.value(), r.sourceRole() == null ? null : SourceRole.parse(r.sourceRole()), date(r.date(), errors),
                r.quote(), enumOrNull(Confidence.class, r.confidence()), FactOrigin.LLM);
    }

    private static LocalDate date(String s, List<String> errors) {
        if (s == null) {
            return null;
        }
        try {
            return LocalDate.parse(s.trim());
        } catch (RuntimeException e) {
            errors.add("date '" + s + "' is not yyyy-MM-dd");
            return null;
        }
    }

    private static <E extends Enum<E>> E enumOrNull(Class<E> type, String raw) {
        if (raw == null) {
            return null;
        }
        try {
            return Enum.valueOf(type, raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
