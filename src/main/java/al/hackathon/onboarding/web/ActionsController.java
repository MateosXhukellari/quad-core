package al.hackathon.onboarding.web;

import al.hackathon.onboarding.domain.CaseAnalysis;
import al.hackathon.onboarding.domain.NextAction;
import al.hackathon.onboarding.domain.Severity;
import al.hackathon.onboarding.domain.SourceRole;
import al.hackathon.onboarding.pipeline.OnboardingPipeline;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import al.hackathon.onboarding.security.CaseAccess;
import al.hackathon.onboarding.security.CurrentUserResolver;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Every proposed next action across all cases, grouped by the role that owns it (the coordinator's chase list). */
@RestController
public class ActionsController {

    private static final Comparator<NextAction> URGENCY = Comparator
            .comparing(NextAction::priority, Comparator.reverseOrder())
            .thenComparing(NextAction::dueDate)
            .thenComparing(NextAction::caseId);

    private final OnboardingPipeline pipeline;
    private final CurrentUserResolver users;
    private final CaseAccess access;

    public ActionsController(OnboardingPipeline pipeline, CurrentUserResolver users, CaseAccess access) {
        this.pipeline = pipeline;
        this.users = users;
        this.access = access;
    }

    /**
     * @param high number of HIGH-priority actions in the group (groups are ordered by it, then by size)
     */
    public record ActionGroup(SourceRole ownerRole, String ownerLabel, int high, List<ActionItem> actions) {
    }

    /** A next action plus the case context the board needs. */
    public record ActionItem(NextAction action, Severity caseRisk, String project) {
    }

    @GetMapping("/api/actions")
    List<ActionGroup> actions() {
        Map<SourceRole, List<ActionItem>> byRole = new LinkedHashMap<>();
        var user = users.current();
        for (CaseAnalysis a : pipeline.analyzeAll()) {
            if (!access.canSee(user, a.employee())) {
                continue;
            }
            for (NextAction x : a.actions()) {
                byRole.computeIfAbsent(x.ownerRole(), r -> new ArrayList<>())
                        .add(new ActionItem(x, a.risk(), a.employee().project()));
            }
        }
        return byRole.entrySet().stream()
                .map(e -> {
                    List<ActionItem> items = e.getValue().stream()
                            .sorted(Comparator.comparing(ActionItem::action, URGENCY)).toList();
                    int high = (int) items.stream().filter(i -> i.action().priority() == Severity.HIGH).count();
                    return new ActionGroup(e.getKey(), items.getFirst().action().ownerLabel(), high, items);
                })
                .sorted(Comparator.comparingInt(ActionGroup::high).reversed()
                        .thenComparing(g -> -g.actions().size())
                        .thenComparing(ActionGroup::ownerLabel))
                .collect(Collectors.toList());
    }
}
