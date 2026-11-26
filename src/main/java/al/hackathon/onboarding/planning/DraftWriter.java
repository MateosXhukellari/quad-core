package al.hackathon.onboarding.planning;

import al.hackathon.onboarding.ai.AiModeService;
import al.hackathon.onboarding.ai.JsonOutput;
import al.hackathon.onboarding.ai.LlmGateway;
import al.hackathon.onboarding.ai.PromptLibrary;
import al.hackathon.onboarding.ai.TraceRecorder;
import al.hackathon.onboarding.config.Json;
import al.hackathon.onboarding.domain.EmployeeCase;
import al.hackathon.onboarding.domain.FactOrigin;
import al.hackathon.onboarding.domain.NextAction;
import al.hackathon.onboarding.ingestion.IngestionAgent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * LLM drafts the follow-up e-mails; rules validate them. Action, owner, due date and priority are fixed by
 * {@link NextActionPlanner} and cannot be changed here. A draft is rejected (template kept, origin FALLBACK) if it
 * does not mention the employee, names any person from the dataset who is not allowed for this action, contains
 * an e-mail address or credential-like text, or is too long.
 */
@Component
public class DraftWriter {

    public static final String AGENT = "NextActionPlanner.drafts";
    private static final Pattern CREDENTIAL = Pattern.compile("(?i)(password|passwd|api[ _-]?key|token|secret)\\s*[:=]");
    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+\\.[\\w.]+");
    static final int MAX_WORDS = 180;

    record DraftOut(String actionId, String draftMessage) {
    }

    record DraftsOut(List<DraftOut> drafts) {
    }

    private final AiModeService mode;
    private final LlmGateway gateway;
    private final PromptLibrary prompts;
    private final TraceRecorder traces;
    private final Set<String> knownPeople;

    public DraftWriter(AiModeService mode, LlmGateway gateway, PromptLibrary prompts, TraceRecorder traces, IngestionAgent ingestion) {
        this.mode = mode;
        this.gateway = gateway;
        this.prompts = prompts;
        this.traces = traces;
        Set<String> people = new HashSet<>();
        ingestion.cases().forEach(c -> {
            people.add(c.name());
            if (c.manager() != null) people.add(c.manager());
        });
        this.knownPeople = Set.copyOf(people);
    }

    public List<NextAction> rewrite(EmployeeCase employee, List<NextAction> actions) {
        if (actions.isEmpty()) {
            return actions;
        }
        if (!mode.online()) {
            traces.offline(employee.caseId(), AGENT, "Template drafts for " + actions.size() + " action(s)");
            return actions;
        }
        Set<String> allowed = new HashSet<>();
        allowed.add(employee.name());
        if (employee.manager() != null) allowed.add(employee.manager());
        actions.stream().map(NextAction::ownerName).filter(Objects::nonNull).forEach(allowed::add);
        String actionsJson = Json.MAPPER.writeValueAsString(actions.stream().map(a -> Map.of(
                "actionId", a.id(), "action", a.action(), "owner", a.ownerDisplay(), "dueDate", a.dueDate().toString(),
                "priority", a.priority().name(), "referenceTemplate", a.draftMessage())).toList());
        PromptLibrary.RenderedPrompt prompt = prompts.render("action-drafts", Map.of(
                "employee", employee.name(), "case_id", employee.caseId(),
                "project", String.valueOf(employee.project()),
                "allowed_names", String.join(", ", allowed),
                "actions", actionsJson));
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                String text = gateway.complete(employee.caseId(), AGENT, prompt).text();
                DraftsOut out = Json.MAPPER.readValue(JsonOutput.extract(text), DraftsOut.class);
                Map<String, String> byId = new HashMap<>();
                if (out != null && out.drafts() != null) {
                    out.drafts().forEach(d -> byId.put(d.actionId(), d.draftMessage()));
                }
                List<NextAction> result = new ArrayList<>();
                List<String> rejected = new ArrayList<>();
                for (NextAction a : actions) {
                    String draft = byId.get(a.id());
                    List<String> errors = validate(draft, employee, allowed);
                    if (errors.isEmpty()) {
                        result.add(a.withDraft(draft.strip(), FactOrigin.LLM));
                    } else {
                        rejected.add(a.id() + ": " + String.join(", ", errors));
                        result.add(a.withDraft(a.draftMessage(), FactOrigin.FALLBACK));
                    }
                }
                if (!rejected.isEmpty()) {
                    traces.note(employee.caseId(), AGENT, prompt.version(), "PARTIAL_FALLBACK", String.join("; ", rejected));
                }
                return result;
            } catch (LlmGateway.LlmUnavailableException e) {
                break;
            } catch (RuntimeException e) {
                traces.note(employee.caseId(), AGENT, prompt.version(), attempt == 1 ? "INVALID_RETRY" : "INVALID", "Output is not valid drafts JSON");
            }
        }
        traces.note(employee.caseId(), AGENT, prompt.version(), "FALLBACK", "Template drafts kept");
        return actions.stream().map(a -> a.withDraft(a.draftMessage(), FactOrigin.FALLBACK)).collect(Collectors.toList());
    }

    List<String> validate(String draft, EmployeeCase employee, Set<String> allowed) {
        List<String> errors = new ArrayList<>();
        if (draft == null || draft.isBlank()) {
            return List.of("missing draft");
        }
        if (!draft.contains(employee.firstName())) errors.add("does not mention " + employee.firstName());
        if (draft.strip().split("\\s+").length > MAX_WORDS) errors.add("too long");
        if (EMAIL.matcher(draft).find()) errors.add("contains an e-mail address");
        if (CREDENTIAL.matcher(draft).find()) errors.add("contains credential-like text");
        knownPeople.stream().filter(p -> !allowed.contains(p) && draft.contains(p))
                .forEach(p -> errors.add("names a person not involved in this action (" + p + ")"));
        return errors;
    }
}
