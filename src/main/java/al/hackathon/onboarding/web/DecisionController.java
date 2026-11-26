package al.hackathon.onboarding.web;

import al.hackathon.onboarding.domain.CoordinatorDecision;
import al.hackathon.onboarding.domain.DecisionRequest;
import al.hackathon.onboarding.pipeline.OnboardingPipeline;
import al.hackathon.onboarding.review.ReviewService;
import java.util.List;
import org.springframework.http.HttpStatus;
import al.hackathon.onboarding.security.CaseAccess;
import al.hackathon.onboarding.security.CurrentUserResolver;
import al.hackathon.onboarding.security.Role;
import al.hackathon.onboarding.security.SecurityMode;
import al.hackathon.onboarding.domain.CaseAnalysis;
import al.hackathon.onboarding.live.LiveEvents;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Coordinator decisions (the human checkpoint).
 * <ul>
 *   <li>{@code POST /api/cases/{id}/decisions} — body {@link DecisionRequest}; 201 with the stored decision,
 *       400 when a rule is broken (e.g. override without reason), 404 for an unknown case</li>
 *   <li>{@code GET /api/cases/{id}/decisions} — the official decision (null until one exists) and the history, newest first</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/cases/{id}/decisions")
public class DecisionController {

    public record Decisions(CoordinatorDecision official, List<CoordinatorDecision> history) {
    }

    private final OnboardingPipeline pipeline;
    private final ReviewService review;
    private final CurrentUserResolver users;
    private final CaseAccess access;
    private final LiveEvents events;

    public DecisionController(OnboardingPipeline pipeline, ReviewService review, CurrentUserResolver users, CaseAccess access,
                              LiveEvents events) {
        this.pipeline = pipeline;
        this.review = review;
        this.users = users;
        this.access = access;
        this.events = events;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CoordinatorDecision decide(@PathVariable String id, @RequestBody DecisionRequest request) {
        var user = users.current();
        access.requireCase(user, id);
        access.requireRole(user, Role.PMO_COORDINATOR);
        // #59: the decider is the authenticated user. In keycloak mode the body's decidedBy is ignored; in dev (off)
        // mode it is kept unless an X-Dev-Name header names the user, so the offline UI keeps working.
        String decidedBy = users.mode() == SecurityMode.KEYCLOAK || CurrentUserResolver.isNamed(user)
                || request.decidedBy() == null || request.decidedBy().isBlank() ? user.name() : request.decidedBy();
        var asUser = new DecisionRequest(request.type(), request.overrideLevel(), request.reason(), decidedBy);
        CaseAnalysis analysis = pipeline.analysis(id);
        CoordinatorDecision decision = review.decide(analysis, asUser);
        // #61: tell every dashboard that may see this case
        Map<String, Object> recorded = new LinkedHashMap<>();
        recorded.put("type", decision.decisionType().name());
        recorded.put("decidedLevel", decision.decidedLevel() == null ? null : decision.decidedLevel().name());
        recorded.put("decidedBy", decision.decidedBy());
        events.publish(LiveEvents.DECISION_RECORDED, id, recorded);
        events.publish(LiveEvents.CASE_UPDATED, id, Map.of("risk", analysis.risk().name(),
                "suggestedLevel", analysis.readiness().suggestedLevel().name(), "reason", "decision"));
        return decision;
    }

    @GetMapping
    public Decisions decisions(@PathVariable String id) {
        access.requireCase(users.current(), id); // 404 unknown, 403 not visible
        return new Decisions(review.officialDecision(id).orElse(null), review.history(id));
    }
}
