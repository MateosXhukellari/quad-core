package al.hackathon.onboarding.input;

import al.hackathon.onboarding.domain.CaseAnalysis;
import al.hackathon.onboarding.domain.ReadinessLevel;
import al.hackathon.onboarding.domain.SourceRole;
import al.hackathon.onboarding.live.LiveEvents;
import al.hackathon.onboarding.pipeline.OnboardingPipeline;
import al.hackathon.onboarding.review.ReviewService;
import al.hackathon.onboarding.security.CurrentUser;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * <ul>
 *   <li>{@code POST /api/cases/{id}/technical-validations} (TECH_LEAD) — body {@code {level, note}}: records the
 *       technical validation as evidence, re-runs the case and returns the new analysis (201). Not the final decision.</li>
 *   <li>{@code POST /api/cases/{id}/notes} (LINE_MANAGER) — body {@code {text}}: a note on a practical blocker.</li>
 *   <li>{@code GET /api/cases/{id}/inputs}: both, oldest first (everyone who may read the case, except HR).</li>
 * </ul>
 * Author = the authenticated user; every input is also written to the audit log, and {@code input.created} plus
 * {@code case.updated} go out on the live stream (#61), so the PMO dashboard sees it without a refresh (#72).
 */
@RestController
public class CaseInputController {

    public record ValidationRequest(ReadinessLevel level, String note) {
    }

    public record NoteRequest(String text) {
    }

    public record InputView(String evidenceId, CaseInput.Kind kind, ReadinessLevel level, String text, String author,
                            String authorRole, java.time.Instant createdAt) {
        static InputView of(CaseInput i) {
            return new InputView(CaseInputService.id(i), i.getKind(), i.getLevel(), i.getText(), i.getAuthor(),
                    i.getAuthorRole(), i.getCreatedAt());
        }
    }

    private final CaseInputService inputs;
    private final OnboardingPipeline pipeline;
    private final ReviewService review;
    private final CurrentUser current;
    private final LiveEvents events;

    public CaseInputController(CaseInputService inputs, OnboardingPipeline pipeline, ReviewService review, CurrentUser current,
                               LiveEvents events) {
        this.inputs = inputs;
        this.pipeline = pipeline;
        this.review = review;
        this.current = current;
        this.events = events;
    }

    @PostMapping("/api/cases/{id}/technical-validations")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('TECH_LEAD')")
    public CaseAnalysis validate(@PathVariable String id, @RequestBody ValidationRequest req) {
        String caseId = pipeline.analysis(id).caseId(); // 404 for an unknown case
        CurrentUser.AppUser u = current.require();
        CaseInput saved = inputs.recordValidation(caseId, req.level(), req.note(), u.username(), u.primaryRole().name());
        review.log(u.auditName(), caseId, "TECH_VALIDATION",
                "technical validation " + CaseInputService.id(saved) + ": " + req.level().label() + "; " + saved.getText());
        return publish(pipeline.reanalyze(caseId, u.auditName()), saved, u, SourceRole.TECHNICAL_LEAD, "READINESS_VALIDATED",
                Map.of("level", req.level().name()));
    }

    @PostMapping("/api/cases/{id}/notes")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('LINE_MANAGER')")
    public CaseAnalysis note(@PathVariable String id, @RequestBody NoteRequest req) {
        String caseId = pipeline.analysis(id).caseId();
        CurrentUser.AppUser u = current.require();
        CaseInput saved = inputs.addBlockerNote(caseId, req.text(), u.username(), u.primaryRole().name());
        review.log(u.auditName(), caseId, "BLOCKER_NOTE", "note " + CaseInputService.id(saved) + ": " + saved.getText());
        return publish(pipeline.reanalyze(caseId, u.auditName()), saved, u, SourceRole.LINE_MANAGER, "BLOCKER_NOTE", null);
    }

    /** Same events as {@code RoleInputService}, so the PMO's toast and live row work for these inputs too. */
    private CaseAnalysis publish(CaseAnalysis a, CaseInput saved, CurrentUser.AppUser u, SourceRole role, String type,
                                 Map<String, String> payload) {
        Map<String, Object> created = new LinkedHashMap<>();
        created.put("inputId", saved.getId());
        created.put("evidenceId", CaseInputService.id(saved));
        created.put("role", role.name());
        created.put("type", type);
        created.put("authorName", u.displayName());
        if (payload != null) {
            created.put("payload", payload);
        }
        events.publish(LiveEvents.INPUT_CREATED, a.caseId(), created);
        events.publish(LiveEvents.CASE_UPDATED, a.caseId(), Map.of("risk", a.risk().name(),
                "suggestedLevel", a.readiness().suggestedLevel().name(), "reason", "input"));
        return a;
    }

    @GetMapping("/api/cases/{id}/inputs")
    @PreAuthorize("hasAnyRole('PMO_COORDINATOR','TECH_LEAD','LINE_MANAGER','MANAGEMENT','EMPLOYEE')")
    public List<InputView> list(@PathVariable String id) {
        String caseId = pipeline.analysis(id).caseId();
        current.requireCase(caseId);
        return inputs.inputs(caseId).stream().map(InputView::of).toList();
    }
}
