package al.hackathon.onboarding.web;

import al.hackathon.onboarding.domain.CaseAnalysis;
import al.hackathon.onboarding.pipeline.OnboardingPipeline;
import al.hackathon.onboarding.review.ReviewService;
import java.util.List;
import al.hackathon.onboarding.security.CaseAccess;
import al.hackathon.onboarding.security.CurrentUserResolver;
import al.hackathon.onboarding.security.Role;
import al.hackathon.onboarding.ingestion.IngestionAgent;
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
    private final CurrentUserResolver users;
    private final CaseAccess access;
    private final IngestionAgent ingestion;

    public CaseController(OnboardingPipeline pipeline, ReviewService review, CurrentUserResolver users, CaseAccess access,
                          IngestionAgent ingestion) {
        this.pipeline = pipeline;
        this.review = review;
        this.users = users;
        this.access = access;
        this.ingestion = ingestion;
    }

    @GetMapping
    public List<CaseSummary> cases() {
        var user = users.current();
        return pipeline.analyzeAll().stream()
                .filter(a -> access.canSee(user, a.employee()))
                .map(a -> CaseSummary.of(a, review.officialDecision(a.caseId()).orElse(null),
                        ingestion.mockCaseIds().contains(a.caseId())))
                .toList();
    }

    @GetMapping("/{id}")
    public CaseAnalysis get(@PathVariable String id) {
        access.requireCase(users.current(), id);
        return pipeline.analysis(id);
    }

    @PostMapping("/{id}/analyze")
    public CaseAnalysis analyze(@PathVariable String id) {
        var user = users.current();
        access.requireCase(user, id);
        access.requireRole(user, Role.PMO_COORDINATOR);
        return pipeline.reanalyze(id, "Coordinator"); // clears cached extractions/traces and writes the REANALYZED audit entry
    }
}
