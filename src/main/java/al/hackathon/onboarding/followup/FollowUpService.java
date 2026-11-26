package al.hackathon.onboarding.followup;

import al.hackathon.onboarding.config.AppProperties;
import al.hackathon.onboarding.domain.CaseAnalysis;
import al.hackathon.onboarding.domain.Finding;
import al.hackathon.onboarding.domain.FindingType;
import al.hackathon.onboarding.domain.NextAction;
import al.hackathon.onboarding.domain.SourceRole;
import al.hackathon.onboarding.inputs.InvalidInputException;
import al.hackathon.onboarding.live.LiveEvents;
import al.hackathon.onboarding.pipeline.OnboardingPipeline;
import al.hackathon.onboarding.review.ReviewService;
import al.hackathon.onboarding.security.CurrentUser;
import al.hackathon.onboarding.security.Role;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * #97: the PMO turns a next action into a tracked follow-up for its owner; the owner acknowledges and completes it.
 * #98: DONE stores the note as evidence {@code FU-<id>} (see {@link FollowUpEvidence}), re-analyses the case and reports
 * which linked findings the rules no longer raise. Store → audit → live event, as in {@code RoleInputService}.
 */
@Service
public class FollowUpService {

    static final Set<FollowUpStatus> OPEN = EnumSet.of(FollowUpStatus.OPEN, FollowUpStatus.ACKNOWLEDGED);

    private final FollowUpRepository repository;
    private final OnboardingPipeline pipeline;
    private final ReviewService review;
    private final LiveEvents events;
    private final AppProperties props;

    public FollowUpService(FollowUpRepository repository, OnboardingPipeline pipeline, ReviewService review, LiveEvents events,
                           AppProperties props) {
        this.repository = repository;
        this.pipeline = pipeline;
        this.review = review;
        this.events = events;
        this.props = props;
    }

    public record NewFollowUp(String actionId, LocalDate dueDate, String note) {
    }

    public record Change(String status, String note) {
    }

    public FollowUp create(CurrentUser.AppUser user, String caseId, NewFollowUp req) {
        CaseAnalysis a = pipeline.analysis(caseId);
        if (req == null || req.actionId() == null || req.actionId().isBlank()) {
            throw new InvalidInputException("actionId is required");
        }
        NextAction action = a.actions().stream().filter(x -> x.id().equals(req.actionId().strip())).findFirst()
                .orElseThrow(() -> new NoSuchElementException("Unknown action " + req.actionId() + " on " + a.caseId()));
        if (!repository.findByCaseIdAndStatusIn(a.caseId(), OPEN).stream().filter(f -> f.getActionId().equals(action.id())).toList().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "There is already an open follow-up for " + action.id());
        }
        String note = clean(req.note());
        FollowUpEntity saved = repository.save(new FollowUpEntity(a.caseId(), action.id(), action.linkedFindingIds(),
                action.action(), action.ownerRole(), action.ownerName(), req.dueDate() == null ? action.dueDate() : req.dueDate(),
                action.priority(), note, user.auditName(), Instant.now()));
        review.log(user.auditName(), a.caseId(), "FOLLOW_UP_CREATED", "FU-" + saved.getId() + " for " + action.ownerRole().label()
                + ": " + action.action() + (note == null ? "" : "; note: " + note));
        publish(LiveEvents.FOLLOW_UP_CREATED, saved, user);
        return view(saved);
    }

    public List<FollowUp> list(CurrentUser.AppUser user, String status, String ownerRole, String caseId) {
        FollowUpStatus st = status == null || status.isBlank() ? null : parseStatus(status);
        SourceRole role = ownerRole == null || ownerRole.isBlank() ? null : SourceRole.parse(ownerRole);
        return repository.findAllByOrderByCreatedAtAscIdAsc().stream()
                .filter(f -> OwnerRoles.mayList(user, f))
                .filter(f -> st == null || f.getStatus() == st)
                .filter(f -> role == null || f.getOwnerRole() == role)
                .filter(f -> caseId == null || caseId.isBlank() || f.getCaseId().equalsIgnoreCase(caseId.strip()))
                .map(this::view)
                .sorted(chaseOrder())
                .toList();
    }

    /** Open and acknowledged follow-ups, for the Today queue (#99). */
    public List<FollowUp> open() {
        return repository.findByStatusIn(OPEN).stream().map(this::view).sorted(chaseOrder()).toList();
    }

    public FollowUp update(CurrentUser.AppUser user, long id, Change req) {
        FollowUpEntity f = repository.findById(id).orElseThrow(() -> new NoSuchElementException("Unknown follow-up " + id));
        if (!user.canSee(f.getCaseId())) {
            throw new AccessDeniedException("You can only see your own onboarding case.");
        }
        FollowUpStatus target = parseStatus(req == null ? null : req.status());
        if (!f.getStatus().isOpen()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "FU-" + id + " is already " + f.getStatus());
        }
        String note = clean(req.note());
        Instant now = Instant.now();
        switch (target) {
            case CANCELLED -> {
                if (!user.has(Role.PMO_COORDINATOR)) {
                    throw new AccessDeniedException("Only the PMO Coordinator cancels a follow-up.");
                }
                f.cancel(now);
            }
            case ACKNOWLEDGED -> {
                requireOwner(user, f);
                if (f.getStatus() != FollowUpStatus.OPEN) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "FU-" + id + " is already acknowledged");
                }
                f.acknowledge(now);
            }
            case DONE -> {
                requireOwner(user, f);
                if (note == null) {
                    throw new InvalidInputException("Say what was done (a note is required to complete a follow-up).");
                }
                f.done(note, user.auditName(), accessSystems(pipeline.analysis(f.getCaseId()), f), now);
            }
            default -> throw new InvalidInputException("status must be ACKNOWLEDGED, DONE or CANCELLED");
        }
        repository.save(f);
        review.log(user.auditName(), f.getCaseId(), "FOLLOW_UP_" + target.name(), "FU-" + id + ": " + f.getTitle()
                + (note == null ? "" : "; note: " + note));
        if (target == FollowUpStatus.DONE) {
            // #98: the note is now evidence; the rules decide what is resolved
            CaseAnalysis after = pipeline.refresh(f.getCaseId(), user.auditName());
            Set<String> open = after.findings().stream().map(Finding::id).collect(Collectors.toSet());
            f.outcome(f.getLinkedFindingIds().stream().filter(x -> !open.contains(x)).toList(),
                    f.getLinkedFindingIds().stream().filter(open::contains).toList());
            repository.save(f);
            events.publish(LiveEvents.CASE_UPDATED, f.getCaseId(), Map.of("risk", after.risk().name(),
                    "suggestedLevel", after.readiness().suggestedLevel().name(), "reason", "follow-up"));
        }
        publish(LiveEvents.FOLLOW_UP_UPDATED, f, user);
        return view(f);
    }

    private static void requireOwner(CurrentUser.AppUser user, FollowUpEntity f) {
        if (!OwnerRoles.mayAct(user, f.getOwnerRole())) {
            throw new AccessDeniedException("Only the " + f.getOwnerRole().label()
                    + ("PMO_ON_BEHALF".equals(OwnerRoles.closableBy(f.getOwnerRole())) ? " (closed by the PMO on their behalf)" : "")
                    + " can update this follow-up.");
        }
    }

    /** Systems of the linked "access not usable" findings: "Orion Portal: awaiting approval" → "Orion Portal". */
    static List<String> accessSystems(CaseAnalysis a, FollowUpEntity f) {
        return a.findings().stream()
                .filter(x -> x.type() == FindingType.ACCESS_INCOMPLETE && f.getLinkedFindingIds().contains(x.id()))
                .map(x -> x.title().contains(": ") ? x.title().substring(0, x.title().indexOf(": ")) : x.title())
                .toList();
    }

    private void publish(String type, FollowUpEntity f, CurrentUser.AppUser by) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("followUpId", f.getId());
        data.put("ownerRole", f.getOwnerRole().name());
        data.put("status", f.getStatus().name());
        data.put("title", f.getTitle());
        data.put("by", by.auditName());
        events.publish(type, f.getCaseId(), data, u -> OwnerRoles.mayList(u, f));
    }

    FollowUp view(FollowUpEntity f) {
        String employee = pipeline.analysis(f.getCaseId()).employee().name();
        LocalDate ref = props.referenceDate();
        int waiting = (int) Math.max(0, ChronoUnit.DAYS.between(f.getCreatedAt().atZone(ZoneOffset.UTC).toLocalDate(),
                LocalDate.now(ZoneOffset.UTC)));
        boolean overdue = f.getStatus().isOpen() && f.getDueDate() != null && f.getDueDate().isBefore(ref);
        boolean done = f.getStatus() == FollowUpStatus.DONE;
        return new FollowUp(f.getId(), f.getCaseId(), employee, f.getActionId(), f.getLinkedFindingIds(), f.getTitle(),
                f.getOwnerRole(), f.getOwnerRole().label(), f.getOwnerName(), OwnerRoles.closableBy(f.getOwnerRole()),
                f.getDueDate(), f.getPriority(), f.getStatus(), f.getNote(), f.getCreatedBy(), f.getCreatedAt(),
                f.getUpdatedAt(), f.getDoneNote(), f.getDoneBy(), f.getDoneAt(), waiting, overdue,
                done ? FollowUpEvidence.evidenceId(f) : null, f.getResolvedFindingIds(), f.getStillOpenFindingIds());
    }

    static Comparator<FollowUp> chaseOrder() {
        return Comparator.comparing(FollowUp::overdue).reversed()
                .thenComparing(Comparator.comparingInt(FollowUp::waitingDays).reversed())
                .thenComparing(FollowUp::id);
    }

    private static FollowUpStatus parseStatus(String raw) {
        try {
            return FollowUpStatus.valueOf(raw.strip().toUpperCase(Locale.ROOT));
        } catch (RuntimeException e) {
            throw new InvalidInputException("status must be one of OPEN, ACKNOWLEDGED, DONE, CANCELLED");
        }
    }

    private static String clean(String note) {
        if (note == null || note.isBlank()) {
            return null;
        }
        String s = note.strip();
        if (s.length() > 1000) {
            throw new InvalidInputException("note is longer than 1000 characters");
        }
        return s;
    }
}
