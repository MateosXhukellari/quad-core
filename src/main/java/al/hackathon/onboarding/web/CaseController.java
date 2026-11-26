package al.hackathon.onboarding.web;

import al.hackathon.onboarding.domain.CaseAnalysis;
import al.hackathon.onboarding.pipeline.OnboardingPipeline;
import al.hackathon.onboarding.review.ReviewService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * JSON API for the Angular UI (dev server proxies {@code /api} to this app, so no CORS config).
 * <ul>
 *   <li>{@code GET /api/cases} — every case as a {@link CaseSummary}, highest risk first</li>
 *   <li>{@code GET /api/cases/{id}} — the full cached {@link CaseAnalysis}</li>
 *   <li>{@code POST /api/cases/{id}/analyze} — re-run the pipeline for one case (audited as REANALYZED)</li>
 * </ul>
 * Unknown case id → 404 (see {@link ApiExceptionHandler}).
 */
@RestController
@RequestMapping("/api/cases")
public class CaseController {

    private final OnboardingPipeline pipeline;
    private final ReviewService review;

    public CaseController(OnboardingPipeline pipeline, ReviewService review) {
        this.pipeline = pipeline;
        this.review = review;
    }

    @GetMapping
    public List<CaseSummary> cases() {
        return pipeline.analyzeAll().stream().map(CaseSummary::of).toList();
    }

    @GetMapping("/{id}")
    public CaseAnalysis get(@PathVariable String id) {
        return pipeline.analysis(id);
    }

    @PostMapping("/{id}/analyze")
    public CaseAnalysis analyze(@PathVariable String id) {
        CaseAnalysis a = pipeline.reanalyze(id);
        review.log("Coordinator", id, "REANALYZED", "suggested=" + a.readiness().suggestedLevel() + " ("
                + a.readiness().confidence() + "), risk=" + a.risk() + ", aiMode=" + a.aiMode());
        return a;
    }
}
