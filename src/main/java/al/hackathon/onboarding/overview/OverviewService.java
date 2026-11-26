package al.hackathon.onboarding.overview;

import al.hackathon.onboarding.config.AppProperties;
import al.hackathon.onboarding.domain.CaseAnalysis;
import al.hackathon.onboarding.domain.EvidenceItem;
import al.hackathon.onboarding.domain.Finding;
import al.hackathon.onboarding.domain.FindingType;
import al.hackathon.onboarding.domain.NextAction;
import al.hackathon.onboarding.domain.ReadinessLevel;
import al.hackathon.onboarding.domain.Severity;
import al.hackathon.onboarding.inputs.RoleInputEntity;
import al.hackathon.onboarding.inputs.RoleInputRepository;
import al.hackathon.onboarding.pipeline.OnboardingPipeline;
import al.hackathon.onboarding.review.AuditEvent;
import al.hackathon.onboarding.review.DecisionEntity;
import al.hackathon.onboarding.review.DecisionRepository;
import al.hackathon.onboarding.review.ReviewService;
import al.hackathon.onboarding.security.CaseAccess;
import al.hackathon.onboarding.security.CurrentUser;
import al.hackathon.onboarding.security.Role;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/** #62: one aggregate over the cases the caller can see, so the dashboards do no number-crunching. */
@Service
public class OverviewService {

    static final int UPCOMING_BUSINESS_DAYS = 5;
    static final int TOP_PER_OWNER = 3;
    static final int ACTIVITY_LIMIT = 50;

    private static final Comparator<NextAction> URGENCY = Comparator
            .comparing(NextAction::priority, Comparator.reverseOrder())
            .thenComparing(NextAction::dueDate, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(NextAction::caseId);

    private final OnboardingPipeline pipeline;
    private final ReviewService review;
    private final DecisionRepository decisions;
    private final RoleInputRepository inputs;
    private final CaseAccess access;
    private final AppProperties props;

    public OverviewService(OnboardingPipeline pipeline, ReviewService review, DecisionRepository decisions,
                           RoleInputRepository inputs, CaseAccess access, AppProperties props) {
        this.pipeline = pipeline;
        this.review = review;
        this.decisions = decisions;
        this.inputs = inputs;
        this.access = access;
        this.props = props;
    }

    public Overview overview(CurrentUser user, LocalDate sinceParam) {
        access.requireRole(user, Role.PMO_COORDINATOR, Role.MANAGEMENT);
        LocalDate asOf = props.referenceDate();
        LocalDate since = sinceParam != null ? sinceParam : asOf.minusDays(7);
        Instant sinceInstant = since.atStartOfDay(ZoneOffset.UTC).toInstant();
        List<CaseAnalysis> cases = pipeline.analyzeAll().stream().filter(a -> access.canSee(user, a.employee())).toList();

        Map<String, Integer> byLevel = new LinkedHashMap<>();
        for (ReadinessLevel l : ReadinessLevel.values()) {
            byLevel.put(l.name(), 0);
        }
        Map<String, Integer> byRisk = new LinkedHashMap<>();
        for (Severity s : List.of(Severity.HIGH, Severity.MEDIUM, Severity.LOW)) {
            byRisk.put(s.name(), 0);
        }
        Map<String, Integer> byMovement = new TreeMap<>();
        Map<String, int[]> byProject = new LinkedHashMap<>();
        Map<String, Double> checklistByCase = new TreeMap<>();
        long confirmed = 0;
        long items = 0;
        for (CaseAnalysis a : cases) {
            byLevel.merge(a.readiness().suggestedLevel().name(), 1, Integer::sum);
            byRisk.merge(a.risk().name(), 1, Integer::sum);
            byMovement.merge(a.employee().movement().label(), 1, Integer::sum);
            int[] p = byProject.computeIfAbsent(a.employee().project() == null ? "" : a.employee().project(), k -> new int[2]);
            p[0]++;
            if (a.risk() == Severity.HIGH) {
                p[1]++;
            }
            int total = a.checklist().size();
            checklistByCase.put(a.caseId(), total == 0 ? 0 : round((double) a.checklistConfirmed() / total));
            confirmed += a.checklistConfirmed();
            items += total;
        }
        List<Overview.ProjectCount> projects = byProject.entrySet().stream()
                .map(e -> new Overview.ProjectCount(e.getKey().isEmpty() ? null : e.getKey(), e.getValue()[0], e.getValue()[1]))
                .sorted(Comparator.comparingInt(Overview.ProjectCount::cases).reversed()
                        .thenComparing(Overview.ProjectCount::highRisk, Comparator.reverseOrder())
                        .thenComparing(p -> p.project() == null ? "" : p.project()))
                .toList();

        List<String> stale = ids(cases.stream().filter(CaseAnalysis::stale));
        List<String> blocked = ids(cases.stream().filter(CaseAnalysis::isBlocked));
        List<String> noDate = ids(cases.stream().filter(a -> a.hasFinding(FindingType.NO_READINESS_DATE)));
        List<String> awaiting = ids(cases.stream().filter(a -> review.officialDecision(a.caseId()).isEmpty()));

        List<NextAction> actions = cases.stream().flatMap(a -> a.actions().stream()).toList();
        Map<String, String> employees = cases.stream().collect(Collectors.toMap(CaseAnalysis::caseId, a -> a.employee().name()));
        List<Overview.OwnerBlockers> owners = actions.stream()
                .collect(Collectors.groupingBy(NextAction::ownerRole, LinkedHashMap::new, Collectors.toList()))
                .entrySet().stream()
                .map(e -> new Overview.OwnerBlockers(e.getKey().name(), e.getValue().getFirst().ownerLabel(), e.getValue().size(),
                        e.getValue().stream().sorted(URGENCY).limit(TOP_PER_OWNER).map(x -> line(x, employees, asOf)).toList()))
                .sorted(Comparator.comparingInt(Overview.OwnerBlockers::open).reversed().thenComparing(Overview.OwnerBlockers::ownerRole))
                .toList();

        LocalDate horizon = addBusinessDays(asOf, UPCOMING_BUSINESS_DAYS);
        List<Overview.ActionLine> upcoming = actions.stream()
                .filter(x -> x.dueDate() != null && !x.dueDate().isAfter(horizon))
                .sorted(Comparator.comparing((NextAction x) -> !x.dueDate().isBefore(asOf)).thenComparing(URGENCY))
                .map(x -> line(x, employees, asOf))
                .toList();

        List<DecisionEntity> allDecisions = decisions.findAll();
        List<RoleInputEntity> allInputs = inputs.findAll();
        int decisionsMade = (int) allDecisions.stream()
                .filter(d -> access.canSee(user, d.getCaseId()) && !d.getDecidedAt().isBefore(sinceInstant)).count();
        List<RoleInputEntity> recentInputs = allInputs.stream()
                .filter(i -> access.canSee(user, i.getCaseId()) && !i.getCreatedAt().isBefore(sinceInstant)).toList();
        int resolved = (int) recentInputs.stream().filter(i -> "BLOCKER_RESOLVED".equals(i.getType())).count();
        int newBlockers = (int) cases.stream().flatMap(a -> a.findings().stream()
                        .filter(f -> f.severity() == Severity.HIGH && citesEvidenceSince(a, f, since)))
                .count();

        List<Overview.Activity> activity = review.recentAudit().stream()
                .filter(e -> kind(e) != null && (e.getCaseId() == null || access.canSee(user, e.getCaseId())))
                .limit(ACTIVITY_LIMIT)
                .map(e -> new Overview.Activity(e.getAt(), kind(e), e.getCaseId(), e.getActor(), summary(e)))
                .toList();

        return new Overview(asOf, since, cases.size(), byLevel, byRisk, projects, byMovement, stale, blocked, noDate, awaiting,
                new Overview.ChecklistCompletion(items == 0 ? 0 : round((double) confirmed / items), checklistByCase),
                owners, upcoming, new Overview.Deltas(newBlockers, resolved, decisionsMade, recentInputs.size()), activity);
    }

    static LocalDate addBusinessDays(LocalDate from, int days) {
        LocalDate d = from;
        int added = 0;
        while (added < days) {
            d = d.plusDays(1);
            if (d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY) {
                added++;
            }
        }
        return d;
    }

    /** input | decision | analysis, or null for audit events the activity feed leaves out. */
    static String kind(AuditEvent e) {
        String t = e.getEventType();
        if (t == null) {
            return null;
        }
        if (t.startsWith("INPUT_")) {
            return "input";
        }
        if (t.startsWith("DECISION")) {
            return "decision";
        }
        return t.equals("REANALYZED") || t.equals("ANALYZED") ? "analysis" : null;
    }

    private static String summary(AuditEvent e) {
        String details = e.getDetails() == null ? "" : e.getDetails();
        return e.getEventType().replace('_', ' ').toLowerCase() + (details.isBlank() ? "" : ": " + details);
    }

    private static boolean citesEvidenceSince(CaseAnalysis a, Finding f, LocalDate since) {
        return f.evidenceIds().stream().map(a::evidence).filter(Objects::nonNull).map(EvidenceItem::date)
                .filter(Objects::nonNull).anyMatch(d -> !d.isBefore(since));
    }

    private static Overview.ActionLine line(NextAction x, Map<String, String> employees, LocalDate asOf) {
        return new Overview.ActionLine(x.caseId(), employees.getOrDefault(x.caseId(), x.employeeName()), x.action(),
                x.ownerRole().name(), x.dueDate(), x.dueDate() != null && x.dueDate().isBefore(asOf), x.priority().name());
    }

    private static List<String> ids(java.util.stream.Stream<CaseAnalysis> s) {
        return s.map(CaseAnalysis::caseId).sorted().toList();
    }

    private static double round(double v) {
        return Math.round(v * 100) / 100.0;
    }

}
