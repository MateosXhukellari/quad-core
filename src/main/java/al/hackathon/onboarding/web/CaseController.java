package al.hackathon.onboarding.web;

import al.hackathon.onboarding.security.Role;
import al.hackathon.onboarding.security.CurrentUser;
import org.springframework.security.access.prepost.PreAuthorize;
import al.hackathon.onboarding.domain.CaseAnalysis;
import al.hackathon.onboarding.pipeline.OnboardingPipeline;
import al.hackathon.onboarding.review.ReviewService;
import java.util.List;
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
    private final CurrentUser current;
    private final IngestionAgent ingestion;

    public CaseController(OnboardingPipeline pipeline, ReviewService review, CurrentUser current, IngestionAgent ingestion) {
        this.pipeline = pipeline;
        this.review = review;
        this.current = current;
        this.ingestion = ingestion;
    }

    /** Every role; employees get only their own case (#24). */
    @GetMapping
    @PreAuthorize("hasAnyRole('PMO_COORDINATOR','TECH_LEAD','LINE_MANAGER','HR','MANAGEMENT','EMPLOYEE')")
    public List<CaseSummary> cases() {
        return pipeline.analyzeAll().stream()
                .filter(a -> current.canSee(a.employee())) // employees: own case only (#24)
                .map(a -> CaseSummary.of(a, review.officialDecision(a.caseId()).orElse(null),
                        ingestion.mockCaseIds().contains(a.caseId())))
                .toList();
    }

    /** Employees: only their own case (403 otherwise). HR: header, start / movement and checklist items 1-3 only. */
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('PMO_COORDINATOR','TECH_LEAD','LINE_MANAGER','HR','MANAGEMENT','EMPLOYEE')")
    public CaseAnalysis get(@PathVariable String id) {
        CaseAnalysis a = pipeline.analysis(id);
        current.requireCase(a.caseId());
        return current.require().roles().equals(java.util.Set.of(Role.HR)) ? forHr(a) : a;
    }

    /** What HR may see: who, when, which movement, the first three checklist items. No evidence, findings or actions. */
    static CaseAnalysis forHr(CaseAnalysis a) {
        return new CaseAnalysis(a.employee(), List.of(), List.of(), List.of(), List.of(), List.of(),
                a.checklist().stream().limit(3).toList(), a.readiness(), List.of(), a.risk(), a.stale(), List.of(),
                a.aiMode(), a.analyzedAt());
    }

    @PostMapping("/{id}/analyze")
    @PreAuthorize("hasRole('PMO_COORDINATOR')")
    public CaseAnalysis analyze(@PathVariable String id) {
        return pipeline.reanalyze(id, current.require().auditName()); // clears cached extractions/traces and writes the REANALYZED audit entry
    }
}
