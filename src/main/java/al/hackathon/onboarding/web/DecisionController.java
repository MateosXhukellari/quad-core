package al.hackathon.onboarding.web;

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

    public DecisionController(OnboardingPipeline pipeline, ReviewService review) {
        this.pipeline = pipeline;
        this.review = review;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CoordinatorDecision decide(@PathVariable String id, @RequestBody DecisionRequest request) {
        return review.decide(pipeline.analysis(id), request);
    }

    @GetMapping
    public Decisions decisions(@PathVariable String id) {
        pipeline.analysis(id); // 404 for an unknown case
        return new Decisions(review.officialDecision(id).orElse(null), review.history(id));
    }
}
