package al.hackathon.onboarding.today;

import al.hackathon.onboarding.config.AppProperties;
import al.hackathon.onboarding.domain.CaseAnalysis;
import al.hackathon.onboarding.domain.CoordinatorDecision;
import al.hackathon.onboarding.domain.NextAction;
import al.hackathon.onboarding.domain.ReadinessLevel;
import al.hackathon.onboarding.domain.Severity;
import al.hackathon.onboarding.followup.FollowUp;
import al.hackathon.onboarding.followup.FollowUpService;
import al.hackathon.onboarding.pipeline.OnboardingPipeline;
import al.hackathon.onboarding.review.AuditEvent;
import al.hackathon.onboarding.review.ReviewService;
import al.hackathon.onboarding.rules.BusinessDays;
import al.hackathon.onboarding.security.CurrentUser;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * #99: what the PMO personally needs to do now.
 * <ul>
 *   <li><b>decide</b>: only where a human decision is useful: new evidence after the official decision, the AI level
 *       changed since it, or no decision while AI and tracker disagree (or claims conflict);</li>
 *   <li><b>chase</b>: open and acknowledged follow-ups (#97), overdue first;</li>
 *   <li><b>suggestedNudges</b>: HIGH next actions due within 2 business days with no open follow-up (max 5);</li>
 *   <li><b>changed</b>: decisions, inputs and follow-ups since the user last looked (latest 20).</li>
 * </ul>
 */
@Service
public class TodayService {

    static final int HEADLINE = 80;
    static final int MAX_NUDGES = 5;
    static final int MAX_CHANGED = 20;

    private final OnboardingPipeline pipeline;
    private final ReviewService review;
    private final FollowUpService followUps;
    private final TodaySeenRepository seen;
    private final AppProperties props;

    public TodayService(OnboardingPipeline pipeline, ReviewService review, FollowUpService followUps, TodaySeenRepository seen,
                        AppProperties props) {
        this.pipeline = pipeline;
        this.review = review;
        this.followUps = followUps;
        this.seen = seen;
        this.props = props;
    }

    public Today today(CurrentUser.AppUser user) {
        List<CaseAnalysis> cases = pipeline.analyzeAll();
        List<AuditEvent> audit = review.recentAudit();
        Instant lastSeen = seen.findById(user.username()).map(TodaySeen::getSeenAt).orElse(null);
        List<FollowUp> open = followUps.open();
        return new Today(props.referenceDate(), lastSeen, decide(cases, audit), chase(open), nudges(cases, open),
                changed(audit, lastSeen));
    }

    public Instant markSeen(CurrentUser.AppUser user) {
        Instant now = Instant.now();
        seen.save(new TodaySeen(user.username(), now));
        return now;
    }

    // ---------------------------------------------------------------- decide

    List<Today.Decide> decide(List<CaseAnalysis> cases, List<AuditEvent> audit) {
        Map<String, List<AuditEvent>> byCase = audit.stream().filter(e -> e.getCaseId() != null)
                .collect(Collectors.groupingBy(AuditEvent::getCaseId));
        List<Today.Decide> out = new ArrayList<>();
        for (CaseAnalysis a : cases) {
            decideOne(a, byCase.getOrDefault(a.caseId(), List.of())).ifPresent(out::add);
        }
        out.sort(Comparator.comparing((Today.Decide d) -> Severity.valueOf(d.risk())).reversed()
                .thenComparing(Today.Decide::changedAt, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(Today.Decide::caseId));
        return out;
    }

    private Optional<Today.Decide> decideOne(CaseAnalysis a, List<AuditEvent> caseAudit) {
        ReadinessLevel ai = a.readiness().suggestedLevel();
        ReadinessLevel tracker = ReadinessLevel.fromTrackerStatus(a.employee().trackerStatus()).orElse(null);
        Optional<CoordinatorDecision> official = review.officialDecision(a.caseId());
        String officialLevel = official.map(CoordinatorDecision::decidedLevel).map(Enum::name).orElse(null);
        Function<Today.Why, Function<String, Function<Instant, Today.Decide>>> make = why -> headline -> at ->
                new Today.Decide(a.caseId(), a.employee().name(), why, cap(headline), ai.name(),
                        tracker == null ? null : tracker.name(), officialLevel, a.risk().name(), at);
        if (official.isPresent()) {
            CoordinatorDecision d = official.get();
            Optional<AuditEvent> newest = caseAudit.stream()
                    .filter(e -> isEvidence(e) && e.getAt().isAfter(d.decidedAt()))
                    .max(Comparator.comparing(AuditEvent::getAt));
            if (newest.isPresent()) {
                return Optional.of(make.apply(Today.Why.NEW_EVIDENCE).apply(evidenceHeadline(newest.get())).apply(newest.get().getAt()));
            }
            if (d.aiSuggestedLevel() != ai) {
                return Optional.of(make.apply(Today.Why.AI_CHANGED)
                        .apply("AI now suggests " + ai.label() + " (was " + d.aiSuggestedLevel().label() + " at your decision)")
                        .apply(d.decidedAt()));
            }
            return Optional.empty();
        }
        if (!a.conflicts().isEmpty()) {
            return Optional.of(make.apply(Today.Why.NO_DECISION_AND_MISMATCH)
                    .apply(conflictHeadline(a.conflicts().getFirst()))
                    .apply(null));
        }
        if (tracker != null && tracker != ai) {
            return Optional.of(make.apply(Today.Why.NO_DECISION_AND_MISMATCH)
                    .apply("AI suggests " + ai.label() + ", tracker says " + a.employee().trackerStatus())
                    .apply(null));
        }
        return Optional.empty();
    }

    /** "Conflicting claims: Line Manager says Final Ready, Technical Lead says Ready with Support". */
    static String conflictHeadline(al.hackathon.onboarding.domain.Conflict c) {
        String winning = c.winning() == null ? null : c.winning().source().label() + " says " + c.winning().level().label();
        String rejected = c.rejected().isEmpty() ? null
                : c.rejected().getFirst().source().label() + " says " + c.rejected().getFirst().level().label();
        if (winning == null || rejected == null) {
            return "Conflicting claims on " + c.subject().toLowerCase();
        }
        return "Conflicting claims: " + rejected + ", " + winning;
    }

    /** What counts as new evidence after a decision: TL validations, notes, role inputs, completed follow-ups. */
    static boolean isEvidence(AuditEvent e) {
        String t = e.getEventType();
        return t != null && (t.equals("TECH_VALIDATION") || t.equals("BLOCKER_NOTE") || t.equals("FOLLOW_UP_DONE")
                || (t.startsWith("INPUT_") && !t.equals("INPUT_ACKNOWLEDGED")));
    }

    static String evidenceHeadline(AuditEvent e) {
        String who = e.getActor() == null ? "Someone" : e.getActor().replaceAll(" \\([A-Z_]+\\)$", "");
        String what = switch (e.getEventType()) {
            case "TECH_VALIDATION" -> "Technical Lead validation";
            case "BLOCKER_NOTE" -> "Line Manager blocker note";
            case "FOLLOW_UP_DONE" -> "follow-up completed";
            default -> "input " + e.getEventType().substring("INPUT_".length()).replace('_', ' ').toLowerCase();
        };
        return "New since your decision: " + what + " by " + who;
    }

    // ---------------------------------------------------------------- chase / nudges

    static List<Today.Chase> chase(List<FollowUp> open) {
        return open.stream().map(f -> new Today.Chase(f.id(), f.caseId(), f.employee(), f.ownerRole().name(), f.ownerLabel(),
                f.ownerName(), f.title(), cap(f.ownerLabel() + (f.ownerName() == null ? "" : " " + f.ownerName()) + ": " + f.title()),
                f.status().name(), f.waitingDays(), f.overdue())).toList();
    }

    List<Today.Nudge> nudges(List<CaseAnalysis> cases, List<FollowUp> open) {
        LocalDate until = BusinessDays.plus(props.referenceDate(), 2);
        List<Today.Nudge> out = new ArrayList<>();
        for (CaseAnalysis a : cases) {
            for (NextAction x : a.actions()) {
                boolean nudged = open.stream().anyMatch(f -> f.caseId().equals(a.caseId())
                        && (f.actionId().equals(x.id()) || f.linkedFindingIds().equals(x.linkedFindingIds())));
                if (x.priority() == Severity.HIGH && x.dueDate() != null && !x.dueDate().isAfter(until) && !nudged) {
                    out.add(new Today.Nudge(a.caseId(), a.employee().name(), x.id(), x.action(),
                            cap(x.ownerLabel() + ": " + x.action()), x.ownerRole().name(), x.ownerLabel(), x.priority().name(),
                            x.dueDate()));
                }
            }
        }
        out.sort(Comparator.comparing(Today.Nudge::dueDate).thenComparing(Today.Nudge::caseId).thenComparing(Today.Nudge::actionId));
        return out.size() <= MAX_NUDGES ? out : List.copyOf(out.subList(0, MAX_NUDGES));
    }

    // ---------------------------------------------------------------- changed

    static List<Today.Changed> changed(List<AuditEvent> audit, Instant lastSeen) {
        return audit.stream()
                .filter(e -> lastSeen == null || e.getAt().isAfter(lastSeen))
                .map(e -> {
                    String kind = kind(e);
                    return kind == null ? null : new Today.Changed(e.getAt(), e.getCaseId(), kind,
                            cap(e.getActor().replaceAll(" \\([A-Z_]+\\)$", "") + ": " + e.getDetails()));
                })
                .filter(java.util.Objects::nonNull)
                .limit(MAX_CHANGED)
                .toList();
    }

    static String kind(AuditEvent e) {
        String t = e.getEventType();
        if (t == null) {
            return null;
        }
        if (t.startsWith("DECISION")) {
            return "decision";
        }
        if (t.startsWith("FOLLOW_UP_")) {
            return "follow-up";
        }
        return isEvidence(e) ? "input" : null;
    }

    static String cap(String s) {
        if (s == null) {
            return null;
        }
        String one = s.replaceAll("\\s+", " ").strip();
        return one.length() <= HEADLINE ? one : one.substring(0, HEADLINE - 1) + "…";
    }
}
