package al.hackathon.onboarding.web;

import al.hackathon.onboarding.pipeline.OnboardingPipeline;
import al.hackathon.onboarding.review.AuditEvent;
import al.hackathon.onboarding.review.AuditRepository;
import al.hackathon.onboarding.review.ReviewService;
import java.util.List;
import al.hackathon.onboarding.security.CaseAccess;
import al.hackathon.onboarding.security.CurrentUserResolver;
import al.hackathon.onboarding.security.Role;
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
    private final CurrentUserResolver users;
    private final CaseAccess access;

    public AuditController(ReviewService review, AuditRepository audit, OnboardingPipeline pipeline,
                           CurrentUserResolver users, CaseAccess access) {
        this.review = review;
        this.audit = audit;
        this.pipeline = pipeline;
        this.users = users;
        this.access = access;
    }

    @GetMapping("/api/audit")
    public List<AuditEvent> recent() {
        var user = users.current();
        boolean seesAll = user.roles().stream().anyMatch(Role::seesAllCases);
        // Case-less events (e.g. AI mode changes) only for roles that see every case
        return review.recentAudit().stream()
                .filter(e -> e.getCaseId() == null ? seesAll : access.canSee(user, e.getCaseId()))
                .toList();
    }

    @GetMapping("/api/cases/{id}/audit")
    public List<AuditEvent> forCase(@PathVariable String id) {
        String caseId = access.requireCase(users.current(), id).caseId(); // 404 unknown, 403 not visible
        return audit.findByCaseIdOrderByAtDescIdDesc(caseId);
    }
}
