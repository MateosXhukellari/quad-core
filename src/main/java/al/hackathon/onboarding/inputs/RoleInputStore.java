package al.hackathon.onboarding.inputs;

import al.hackathon.onboarding.config.Json;
import al.hackathon.onboarding.domain.EmployeeCase;
import al.hackathon.onboarding.domain.EvidenceItem;
import al.hackathon.onboarding.domain.EvidenceType;
import al.hackathon.onboarding.domain.Fact;
import al.hackathon.onboarding.domain.FactOrigin;
import al.hackathon.onboarding.domain.SourceRole;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;

/**
 * Turns stored stakeholder inputs (#60) into pipeline input: one {@link EvidenceItem} {@code EV-IN-<id>} per input and at
 * most one {@link Fact} with origin {@link FactOrigin#HUMAN_INPUT}. Read by the pipeline on every analysis, so a
 * re-analysis sees the newest inputs. No LLM is involved.
 */
@Component
public class RoleInputStore {

    static final int MAX_QUOTE_WORDS = 25;
    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {
    };

    private final RoleInputRepository repository;

    public RoleInputStore(RoleInputRepository repository) {
        this.repository = repository;
    }

    public record CaseInputs(List<EvidenceItem> evidence, List<Fact> facts) {
    }

    public CaseInputs forCase(EmployeeCase c) {
        List<EvidenceItem> evidence = new ArrayList<>();
        List<Fact> facts = new ArrayList<>();
        for (RoleInputEntity e : repository.findByCaseIdOrderByCreatedAtAscIdAsc(c.caseId())) {
            RoleInputType type = RoleInputType.valueOf(e.getType());
            Map<String, Object> payload = payload(e);
            String sentence = type.sentence(c, e.getAuthorName(), payload);
            String body = sentence + (e.getNote() == null || e.getNote().isBlank() ? "" : " Note: " + e.getNote().trim());
            String id = RoleInput.evidenceId(e.getId());
            LocalDate date = e.getCreatedAt().atZone(ZoneOffset.UTC).toLocalDate();
            evidence.add(new EvidenceItem(id, EvidenceType.UPDATE, date, type.sourceRole(), SourceRole.PMO_COORDINATOR,
                    c.caseId(), c.project(), null, "Dashboard input: " + label(type) + " (" + e.getAuthorName() + ")", body));
            type.fact(payload).ifPresent(f -> facts.add(new Fact(id, c.caseId(), f.type(), f.subject(), f.value(),
                    type.sourceRole(), date, quote(sentence), f.confidence(), FactOrigin.HUMAN_INPUT)));
        }
        return new CaseInputs(List.copyOf(evidence), List.copyOf(facts));
    }

    static Map<String, Object> payload(RoleInputEntity e) {
        return Json.MAPPER.readValue(e.getPayload(), MAP);
    }

    /** The first {@value MAX_QUOTE_WORDS} words of the sentence: still a verbatim substring of the body. */
    static String quote(String sentence) {
        String[] words = sentence.trim().split("\\s+");
        return words.length <= MAX_QUOTE_WORDS ? sentence.trim() : String.join(" ", Arrays.copyOf(words, MAX_QUOTE_WORDS));
    }

    static String label(RoleInputType t) {
        String s = t.name().replace('_', ' ').toLowerCase();
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
