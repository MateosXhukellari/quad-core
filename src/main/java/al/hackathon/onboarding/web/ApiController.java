package al.hackathon.onboarding.web;

import al.hackathon.onboarding.domain.CaseAnalysis;
import al.hackathon.onboarding.domain.ReadinessLevel;
import al.hackathon.onboarding.domain.Severity;
import al.hackathon.onboarding.ingestion.IngestionAgent;
import al.hackathon.onboarding.pipeline.OnboardingPipeline;
import java.util.List;
import java.util.NoSuchElementException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Issue #10 — REST entry points to the pipeline (used by the UI, scripts and tests). */
@RestController
@RequestMapping("/api/cases")
public class ApiController {

    /** Dashboard-sized summary of one case. */
    public record CaseSummary(String caseId, String employee, String project, String trackerStatus,
                              ReadinessLevel suggestedLevel, String confidence, Severity risk, boolean stale,
                              int gaps, int conflicts, int openActions, long checklistConfirmed) {

        static CaseSummary of(CaseAnalysis a) {
            return new CaseSummary(a.caseId(), a.employee().name(), a.employee().project(), a.employee().trackerStatus(),
                    a.readiness().suggestedLevel(), a.readiness().confidence().name(), a.risk(), a.stale(),
                    a.findings().size(), a.conflicts().size(), a.actions().size(), a.checklistConfirmed());
        }
    }

    public record ErrorBody(String error) {
    }

    private final OnboardingPipeline pipeline;
    private final IngestionAgent ingestion;

    public ApiController(OnboardingPipeline pipeline, IngestionAgent ingestion) {
        this.pipeline = pipeline;
        this.ingestion = ingestion;
    }

    /** All cases, highest risk first. */
    @GetMapping
    public List<CaseSummary> cases() {
        return pipeline.analyzeAll().stream().map(CaseSummary::of).toList();
    }

    @GetMapping("/{caseId}")
    public CaseAnalysis caseAnalysis(@PathVariable String caseId) {
        return pipeline.analysis(known(caseId));
    }

    /** Re-runs the pipeline for one case (clears cached extractions and traces) and writes an audit entry. */
    @PostMapping("/{caseId}/analyze")
    public CaseAnalysis analyze(@PathVariable String caseId) {
        return pipeline.reanalyze(known(caseId), "api");
    }

    private String known(String caseId) {
        return ingestion.findCase(caseId).orElseThrow(() -> new NoSuchElementException("Unknown case " + caseId)).caseId();
    }

    @ExceptionHandler(NoSuchElementException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ErrorBody notFound(NoSuchElementException e) {
        return new ErrorBody(e.getMessage());
    }
}
