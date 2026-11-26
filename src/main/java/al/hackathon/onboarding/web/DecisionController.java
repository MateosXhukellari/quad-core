package al.hackathon.onboarding.web;

import al.hackathon.onboarding.domain.CaseAnalysis;
import al.hackathon.onboarding.live.LiveEvents;
import java.util.LinkedHashMap;
import java.util.Map;
import al.hackathon.onboarding.security.CurrentUser;
import org.springframework.security.access.prepost.PreAuthorize;
import al.hackathon.onboarding.domain.CoordinatorDecision;
import al.hackathon.onboarding.domain.DecisionRequest;
import al.hackathon.onboarding.pipeline.OnboardingPipeline;
import al.hackathon.onboarding.review.ReviewService;
import java.util.List;
import org.springframework.http.HttpStatus;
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
    private final CurrentUser current;
    private final LiveEvents events;

    public DecisionController(OnboardingPipeline pipeline, ReviewService review, CurrentUser current, LiveEvents events) {
        this.pipeline = pipeline;
        this.review = review;
        this.current = current;
        this.events = events;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('PMO_COORDINATOR')") // the final human decision; the Technical Lead validates, not decides
    public CoordinatorDecision decide(@PathVariable String id, @RequestBody DecisionRequest request) {
        // "decided by" is the authenticated user + role, never a name typed into the request
        DecisionRequest signed = new DecisionRequest(request.type(), request.overrideLevel(), request.reason(),
                current.require().auditName());
        CaseAnalysis analysis = pipeline.analysis(id);
        CoordinatorDecision decision = review.decide(analysis, signed);
        // #61: tell every dashboard that may see this case
        Map<String, Object> recorded = new LinkedHashMap<>();
        recorded.put("type", decision.decisionType().name());
        recorded.put("decidedLevel", decision.decidedLevel() == null ? null : decision.decidedLevel().name());
        recorded.put("decidedBy", decision.decidedBy());
        events.publish(LiveEvents.DECISION_RECORDED, analysis.caseId(), recorded);
        events.publish(LiveEvents.CASE_UPDATED, analysis.caseId(), Map.of("risk", analysis.risk().name(),
                "suggestedLevel", analysis.readiness().suggestedLevel().name(), "reason", "decision"));
        return decision;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('PMO_COORDINATOR','TECH_LEAD','LINE_MANAGER','MANAGEMENT','EMPLOYEE')")
    public Decisions decisions(@PathVariable String id) {
        current.requireCase(pipeline.analysis(id).caseId()); // 404 for an unknown case, 403 for someone else's
        return new Decisions(review.officialDecision(id).orElse(null), review.history(id));
    }
}
