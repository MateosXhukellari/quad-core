package al.hackathon.onboarding.web;

import al.hackathon.onboarding.security.CurrentUser;
import org.springframework.security.access.prepost.PreAuthorize;
import al.hackathon.onboarding.domain.EvidenceItem;
import al.hackathon.onboarding.pipeline.OnboardingPipeline;
import java.util.NoSuchElementException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Evidence side panel: {@code GET /api/cases/{id}/evidence/{evidenceId}?quote=} returns one evidence item of the case
 * with its body split around the cited quote, so the UI highlights it without parsing or injecting HTML.
 * Only evidence linked to the case is served; anything else is 404 (see {@link ApiExceptionHandler}).
 */
@RestController
public class EvidenceController {

    private final OnboardingPipeline pipeline;
    private final CurrentUser current;

    public EvidenceController(OnboardingPipeline pipeline, CurrentUser current) {
        this.pipeline = pipeline;
        this.current = current;
    }

    @GetMapping("/api/cases/{id}/evidence/{evidenceId}")
    @PreAuthorize("hasAnyRole('PMO_COORDINATOR','TECH_LEAD','LINE_MANAGER','MANAGEMENT','EMPLOYEE')")
    public EvidenceView evidence(@PathVariable String id, @PathVariable String evidenceId,
                                 @RequestParam(required = false) String quote) {
        var analysis = pipeline.analysis(id);
        current.requireCase(analysis.caseId());
        EvidenceItem item = analysis.evidence(evidenceId);
        if (item == null) {
            throw new NoSuchElementException("No evidence " + evidenceId + " for case " + id);
        }
        return EvidenceView.of(item, quote);
    }
}
