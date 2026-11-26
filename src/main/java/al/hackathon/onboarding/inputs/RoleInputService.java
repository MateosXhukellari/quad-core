package al.hackathon.onboarding.inputs;

import al.hackathon.onboarding.config.Json;
import al.hackathon.onboarding.domain.CaseAnalysis;
import al.hackathon.onboarding.live.LiveEvents;
import al.hackathon.onboarding.pipeline.OnboardingPipeline;
import al.hackathon.onboarding.review.ReviewService;
import al.hackathon.onboarding.security.CurrentUser;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * #60: a stakeholder acts in their dashboard → stored input → cited evidence + structured fact → the case is re-analysed →
 * {@code input.created} and {@code case.updated} reach the dashboards (#61). The tracker is never changed; only a
 * coordinator decision sets the official status.
 */
@Service
public class RoleInputService {

    private final RoleInputRepository repository;
    private final RoleInputStore store;
    private final OnboardingPipeline pipeline;
    private final LiveEvents events;
    private final ReviewService review;
    private final Clock clock;

    public RoleInputService(RoleInputRepository repository, RoleInputStore store, OnboardingPipeline pipeline,
                            LiveEvents events, ReviewService review) {
        this.repository = repository;
        this.store = store;
        this.pipeline = pipeline;
        this.events = events;
        this.review = review;
        this.clock = Clock.systemUTC();
    }

    public record NewInput(String type, Map<String, Object> payload, String note) {
    }

    public RoleInput create(CurrentUser.AppUser user, String caseId, NewInput in) {
        String id = requireCase(user, caseId);
        RoleInputType type = RoleInputType.parse(in.type());
        if (!user.has(type.role())) {
            throw new InvalidInputException(type + " can only be sent by " + type.role() + " (you are " + user.roles() + ")");
        }
        Map<String, Object> payload = new LinkedHashMap<>(in.payload() == null ? Map.of() : in.payload());
        type.validate(payload);
        String note = in.note() == null || in.note().isBlank() ? null : in.note().trim();
        if (note != null && note.length() > 1000) {
            throw new InvalidInputException("note is longer than 1000 characters");
        }
        RoleInputEntity saved = repository.save(new RoleInputEntity(id, type.role().name(),
                user.username(), user.displayName(), type.name(),
                Json.MAPPER.writeValueAsString(payload), note, Instant.now(clock)));
        RoleInput view = view(saved);
        review.log(user.auditName(), id, "INPUT_" + type.name(), view.evidenceId() + " " + payload + (note == null ? "" : " note=" + note));

        Map<String, Object> created = new LinkedHashMap<>();
        created.put("inputId", saved.getId());
        created.put("role", saved.getRole());
        created.put("type", saved.getType());
        created.put("authorName", saved.getAuthorName());
        events.publish(LiveEvents.INPUT_CREATED, id, created);

        CaseAnalysis a = pipeline.refresh(id, user.auditName());
        events.publish(LiveEvents.CASE_UPDATED, id, Map.of("risk", a.risk().name(),
                "suggestedLevel", a.readiness().suggestedLevel().name(), "reason", "input"));
        return view;
    }

    public List<RoleInput> forCase(CurrentUser.AppUser user, String caseId) {
        String id = requireCase(user, caseId);
        return repository.findByCaseIdOrderByCreatedAtAscIdAsc(id).reversed().stream().map(RoleInputService::view).toList();
    }

    public List<RoleInput> inbox(CurrentUser.AppUser user, boolean openOnly) {
        var rows = openOnly ? repository.findByAcknowledgedAtIsNullOrderByCreatedAtDescIdDesc()
                : repository.findAllByOrderByCreatedAtDescIdDesc();
        return rows.stream().filter(r -> user.canSee(r.getCaseId())).map(RoleInputService::view).toList();
    }

    @Transactional
    public RoleInput acknowledge(CurrentUser.AppUser user, long id) {
        RoleInputEntity e = repository.findById(id).orElseThrow(() -> new NoSuchElementException("Unknown input " + id));
        if (!user.canSee(e.getCaseId())) {
            throw new AccessDeniedException("You may not see case " + e.getCaseId());
        }
        if (e.getAcknowledgedAt() == null) {
            e.acknowledge(user.auditName(), Instant.now(clock));
            repository.save(e);
            review.log(user.auditName(), e.getCaseId(), "INPUT_ACKNOWLEDGED", RoleInput.evidenceId(id));
            events.publish(LiveEvents.INPUT_ACKNOWLEDGED, e.getCaseId(), Map.of("inputId", id, "acknowledgedBy", user.auditName()));
        }
        return view(e);
    }

    /** 404 for an unknown case, 403 for a case this user may not see; returns the canonical case id. */
    private String requireCase(CurrentUser.AppUser user, String caseId) {
        String id = pipeline.analysis(caseId).caseId();
        if (!user.canSee(id)) {
            throw new AccessDeniedException("You can only see your own onboarding case.");
        }
        return id;
    }

    static RoleInput view(RoleInputEntity e) {
        return new RoleInput(e.getId(), e.getCaseId(), e.getRole(), e.getAuthorName(), e.getType(), RoleInputStore.payload(e),
                e.getNote(), RoleInput.evidenceId(e.getId()), e.getCreatedAt(), e.getAcknowledgedAt(), e.getAcknowledgedBy());
    }
}
