package al.hackathon.onboarding.extraction;

import al.hackathon.onboarding.domain.AccessSignal;
import al.hackathon.onboarding.domain.EvidenceItem;
import al.hackathon.onboarding.domain.Fact;
import al.hackathon.onboarding.domain.ReadinessLevel;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Guardrail for Evidence Extractor output (schema: {@code schemas/fact.schema.json}). A fact is rejected when:
 * a required field is missing, the enum value is invalid for its type, the evidenceId/employeeCase do not match
 * the evidence item, the quote is longer than 25 words or is NOT a verbatim substring of the evidence body,
 * or any field looks like a credential.
 */
@Component
public class FactValidator {

    public static final int MAX_QUOTE_WORDS = 25;

    private static final Pattern CREDENTIAL = Pattern.compile(
            "(?i)(password|passwd|pwd|passcode|secret|api[ _-]?key|access[ _-]?token|token)\\s*[:=]"
                    + "|\\b(sk|pk|ghp|gho)[-_][A-Za-z0-9_-]{8,}");

    public List<String> validate(Fact f, EvidenceItem item) {
        List<String> errors = new ArrayList<>();
        if (f == null) {
            return List.of("fact is null");
        }
        String where = "fact[" + f.subject() + "]";
        if (f.factType() == null) errors.add(where + ": factType missing or not one of ACCESS_STATE|READINESS_CLAIM|MISSING_INFO|REQUEST|DOC_LOCATION|BLOCKER");
        if (isBlank(f.subject())) errors.add(where + ": subject is required");
        if (isBlank(f.value())) errors.add(where + ": value is required");
        if (f.sourceRole() == null) errors.add(where + ": sourceRole is required");
        if (f.date() == null) errors.add(where + ": date is required (yyyy-MM-dd)");
        if (f.confidence() == null) errors.add(where + ": confidence must be LOW|MEDIUM|HIGH");
        if (!Objects.equals(f.evidenceId(), item.id())) errors.add(where + ": evidenceId must be " + item.id());
        if (item.employeeCase() != null && !Objects.equals(f.employeeCase(), item.employeeCase())) {
            errors.add(where + ": employeeCase must be " + item.employeeCase());
        }
        if (f.factType() != null && f.value() != null) {
            switch (f.factType()) {
                case ACCESS_STATE -> {
                    if (AccessSignal.parse(f.value()).isEmpty()) {
                        errors.add(where + ": ACCESS_STATE value must be one of REQUESTED|PENDING|AWAITING_APPROVAL|APPROVED|NOT_PROVISIONED|PROVISIONED|ACTIVE|USABLE");
                    }
                }
                case READINESS_CLAIM -> {
                    if (ReadinessLevel.parse(f.value()).isEmpty()) {
                        errors.add(where + ": READINESS_CLAIM value must be a readiness level id");
                    }
                }
                default -> { /* free text */ }
            }
        }
        if (isBlank(f.quote())) {
            errors.add(where + ": quote is required");
        } else {
            if (wordCount(f.quote()) > MAX_QUOTE_WORDS) errors.add(where + ": quote exceeds " + MAX_QUOTE_WORDS + " words");
            if (!isVerbatim(f.quote(), item.body())) errors.add(where + ": quote is not a verbatim substring of " + item.id());
        }
        for (String field : new String[] {f.subject(), f.value(), f.quote()}) {
            if (field != null && CREDENTIAL.matcher(field).find()) {
                errors.add(where + ": looks like a credential — credentials must never be extracted");
                break;
            }
        }
        return errors;
    }

    public static boolean isVerbatim(String quote, String body) {
        return normalise(body).contains(normalise(quote));
    }

    /** Whitespace and typographic quotes are normalised; wording and case are not. */
    static String normalise(String s) {
        return s.replace('’', '\'').replace('‘', '\'').replace('“', '"').replace('”', '"')
                .replaceAll("\\s+", " ").strip();
    }

    static int wordCount(String s) {
        String t = s.strip();
        return t.isEmpty() ? 0 : t.split("\\s+").length;
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
