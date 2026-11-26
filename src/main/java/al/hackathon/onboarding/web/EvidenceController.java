package al.hackathon.onboarding.web;

import al.hackathon.onboarding.domain.EvidenceItem;
import al.hackathon.onboarding.pipeline.OnboardingPipeline;
import java.util.NoSuchElementException;
import al.hackathon.onboarding.security.CaseAccess;
import al.hackathon.onboarding.security.CurrentUserResolver;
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
    private final CurrentUserResolver users;
    private final CaseAccess access;

    public EvidenceController(OnboardingPipeline pipeline, CurrentUserResolver users, CaseAccess access) {
        this.pipeline = pipeline;
        this.users = users;
        this.access = access;
    }

    @GetMapping("/api/cases/{id}/evidence/{evidenceId}")
    public EvidenceView evidence(@PathVariable String id, @PathVariable String evidenceId,
                                 @RequestParam(required = false) String quote) {
        access.requireCase(users.current(), id);
        EvidenceItem item = pipeline.analysis(id).evidence(evidenceId);
        if (item == null) {
            throw new NoSuchElementException("No evidence " + evidenceId + " for case " + id);
        }
        return EvidenceView.of(item, quote);
    }
}
