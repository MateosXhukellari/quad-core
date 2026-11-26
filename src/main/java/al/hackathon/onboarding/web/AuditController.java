package al.hackathon.onboarding.web;

import org.springframework.security.access.prepost.PreAuthorize;
import al.hackathon.onboarding.pipeline.OnboardingPipeline;
import al.hackathon.onboarding.review.AuditEvent;
import al.hackathon.onboarding.review.AuditRepository;
import al.hackathon.onboarding.review.ReviewService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * Read-only view of the append-only audit log (#11): decisions with the AI suggestion they were made against, and
 * re-analyses.
 * <ul>
 *   <li>{@code GET /api/audit}: latest 200 entries, newest first</li>
 *   <li>{@code GET /api/cases/{id}/audit}: entries for one case, newest first (404 for an unknown case)</li>
 * </ul>
 */
@RestController
public class AuditController {

    private final ReviewService review;
    private final AuditRepository audit;
    private final OnboardingPipeline pipeline;

    public AuditController(ReviewService review, AuditRepository audit, OnboardingPipeline pipeline) {
        this.review = review;
        this.audit = audit;
        this.pipeline = pipeline;
    }

    @GetMapping("/api/audit")
    @PreAuthorize("hasAnyRole('PMO_COORDINATOR','MANAGEMENT')")
    public List<AuditEvent> recent() {
        return review.recentAudit();
    }

    @GetMapping("/api/cases/{id}/audit")
    @PreAuthorize("hasAnyRole('PMO_COORDINATOR','MANAGEMENT','TECH_LEAD')")
    public List<AuditEvent> forCase(@PathVariable String id) {
        String caseId = pipeline.analysis(id).caseId(); // 404 for an unknown case
        return audit.findByCaseIdOrderByAtDescIdDesc(caseId);
    }
}
