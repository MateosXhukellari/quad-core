package al.hackathon.onboarding.planning;

import al.hackathon.onboarding.config.OnboardingConfig;
import al.hackathon.onboarding.domain.AccessRecord;
import al.hackathon.onboarding.domain.Claim;
import al.hackathon.onboarding.domain.Conflict;
import al.hackathon.onboarding.domain.EmployeeCase;
import al.hackathon.onboarding.domain.Fact;
import al.hackathon.onboarding.domain.FactOrigin;
import al.hackathon.onboarding.domain.FactType;
import al.hackathon.onboarding.domain.Finding;
import al.hackathon.onboarding.domain.FindingType;
import al.hackathon.onboarding.domain.NextAction;
import al.hackathon.onboarding.domain.ReadinessLevel;
import al.hackathon.onboarding.domain.Severity;
import al.hackathon.onboarding.domain.SourceRole;
import al.hackathon.onboarding.rules.AccessIncompleteRule;
import al.hackathon.onboarding.rules.BusinessDays;
import al.hackathon.onboarding.rules.CaseContext;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Agent 6 — Next-Action Planner (rules). Inputs: case context, findings, resolved conflicts. Output: one
 * {@link NextAction} per open finding or conflict (an ON_TRACK-unverified finding absorbs the NO_KT_EVIDENCE one).
 * <ul>
 *   <li>Owner role = {@code data/config/owner-mapping.json} keyed by {@link Finding#ownerKey()}; never invented.</li>
 *   <li>Owner name only when the dataset has it: the tracker's Manager column for a Line Manager action;
 *       every other action is flagged "owner name unknown".</li>
 *   <li>Priority = finding / conflict severity; due = reference date + 1/3/5 business days for HIGH/MEDIUM/LOW.</li>
 *   <li>Access actions look up their {@link AccessRecord} through {@link AccessIncompleteRule#recordFor}, so the
 *       finding-id scheme lives in one place.</li>
 * </ul>
 * Draft messages are deterministic templates (an LLM may later rewrite the wording only). Nothing is ever sent.
 */
@Component
public class RuleBasedActionPlanner implements NextActionPlanner {

    static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("dd-MMM", Locale.ENGLISH);
    static final DateTimeFormatter LONG = DateTimeFormatter.ofPattern("EEE dd MMM yyyy", Locale.ENGLISH);

    private static final AccessIncompleteRule ACCESS_RULE = new AccessIncompleteRule();

    private record Plan(String action, String subject, String body, String ask) {
    }

    @Override
    public List<NextAction> plan(CaseContext ctx, List<Finding> findings, List<Conflict> conflicts) {
        List<NextAction> out = new ArrayList<>();
        boolean onTrackUnverified = findings.stream()
                .anyMatch(f -> f.type() == FindingType.UNVERIFIED_STATUS && "ON_TRACK".equals(f.qualifier()));
        for (Finding f : findings) {
            if (f.type() == FindingType.NO_KT_EVIDENCE && onTrackUnverified) {
                continue; // merged into the UNVERIFIED_STATUS:ON_TRACK action (same owner, same ask)
            }
            List<String> links = new ArrayList<>(List.of(f.id()));
            if (f.type() == FindingType.UNVERIFIED_STATUS && "ON_TRACK".equals(f.qualifier())) {
                findings.stream().filter(o -> o.type() == FindingType.NO_KT_EVIDENCE).forEach(o -> links.add(o.id()));
            }
            Plan p = planFor(ctx, f);
            out.add(build(ctx, out.size() + 1, f.ownerKey(), f.severity(), links, p, f.evidenceIds()));
        }
        for (Conflict c : conflicts) {
            out.add(build(ctx, out.size() + 1, "READINESS_CONFLICT", c.severity(), List.of(c.id()), planFor(ctx, c), c.evidenceIds()));
        }
        out.sort(Comparator.comparing(NextAction::priority).reversed().thenComparing(NextAction::dueDate).thenComparing(NextAction::id));
        return List.copyOf(out);
    }

    private NextAction build(CaseContext ctx, int n, String ownerKey, Severity priority, List<String> links, Plan p,
                             List<String> evidenceIds) {
        OnboardingConfig.OwnerMapping m = ctx.config().ownerFor(ownerKey);
        SourceRole role = SourceRole.parse(m.ownerRole());
        String name = role == SourceRole.LINE_MANAGER ? ctx.employee().manager() : null;
        LocalDate due = BusinessDays.plus(ctx.referenceDate(), priority.dueInBusinessDays());
        String id = ctx.caseId() + "-A" + n;
        String label = ctx.config().roleLabel(role);
        NextAction a = new NextAction(id, ctx.caseId(), ctx.employee().name(), p.action(), role, label, name, due, priority,
                List.copyOf(links), null, FactOrigin.RULE);
        return a.withDraft(templateDraft(ctx.employee(), a, p, evidenceIds), FactOrigin.RULE);
    }

    private Plan planFor(CaseContext ctx, Finding f) {
        EmployeeCase e = ctx.employee();
        String first = e.firstName();
        return switch (f.type()) {
            case ACCESS_INCOMPLETE -> accessPlan(ctx, f);
            case MISSING_PROJECT -> new Plan(
                    "Confirm " + e.name() + "'s project assignment and exact role",
                    "Project and role for " + e.name(),
                    e.name() + " (" + e.movement().label() + ", started " + fmt(e.startDate()) + ") has no project in the onboarding tracker, so the role, KT owner and readiness expectations are undefined.",
                    "confirm the project, exact role and KT owner");
            case MISSING_MANAGER -> new Plan(
                    "Record the Line Manager for " + e.name() + " (" + e.movement().label() + " to " + Optional.ofNullable(e.project()).orElse("unknown project") + ")",
                    "Line Manager for " + e.name(),
                    "The onboarding tracker has no manager for " + e.name() + ", so nobody owns practical blockers or follows local progress.",
                    "confirm who the Line Manager is");
            case UNANSWERED_REQUEST -> {
                Fact req = ctx.facts(FactType.REQUEST).stream().filter(r -> f.evidenceIds().contains(r.evidenceId())).findFirst().orElseThrow();
                yield new Plan(
                        "Escalate the unanswered " + req.date().format(SHORT) + " request: " + lowerFirst(req.value()) + " for " + first,
                        "Reminder: " + req.subject() + " for " + e.name(),
                        "On " + req.date().format(SHORT) + " PMO asked: \"" + req.quote() + "\" No reply has been recorded as of " + ctx.referenceDate().format(SHORT) + ".",
                        lowerFirst(req.value()));
            }
            case STALE_STATUS -> new Plan(
                    "Refresh " + first + "'s tracker status (\"" + e.trackerStatus() + "\", last updated " + fmt(e.lastUpdate()) + ") with current evidence",
                    "Status check for " + e.name(),
                    "The tracker still shows \"" + e.trackerStatus() + "\" from " + fmt(e.lastUpdate()) + ", " + (e.lastUpdate() == null ? "an unknown number of" : String.valueOf(java.time.temporal.ChronoUnit.DAYS.between(e.lastUpdate(), ctx.referenceDate()))) + " days ago.",
                    "share the current status, open blockers and KT progress");
            case UNVERIFIED_STATUS -> "BLOCKED".equals(f.qualifier())
                    ? new Plan(
                            "Ask " + Optional.ofNullable(e.manager()).orElse("the Line Manager") + " what is blocking " + first + ", who owns it and when it will be resolved",
                            "What is blocking " + e.name() + "?",
                            "The tracker marks " + e.name() + " as Blocked (" + fmt(e.lastUpdate()) + "), but no blocker, owner or resolution date is recorded.",
                            "describe the blocker, its owner and the expected resolution date")
                    : new Plan(
                            "Ask the Technical Lead for evidence behind \"" + e.trackerStatus() + "\" for " + first + " (KT plan, shadowing / execution observed)",
                            "Evidence for " + e.name() + "'s \"" + e.trackerStatus() + "\" status",
                            "The tracker says \"" + e.trackerStatus() + "\" but no KT update, observation or access confirmation supports it.",
                            "share the KT plan and what you have observed so far");
            case NO_KT_EVIDENCE -> new Plan(
                    "Ask the Technical Lead to record " + first + "'s KT plan and shadowing / execution evidence (tracker: \"" + e.trackerStatus() + "\")",
                    "KT evidence for " + e.name(),
                    "The tracker shows \"" + e.trackerStatus() + "\" for " + e.name() + ", but there is no KT plan or Technical Lead update on record.",
                    "record the agreed KT topics and the current level (shadowing / supported / independent)");
            case NO_READINESS_DATE -> new Plan(
                    "Schedule " + first + "'s final readiness review and record the expected readiness date",
                    "Final readiness review date for " + e.name(),
                    first + " reported on " + f.evidenceIds().stream().map(ctx::evidenceById).filter(x -> x != null).map(x -> x.date().format(SHORT)).findFirst().orElse("?")
                            + " that no date for the final readiness review has been given.",
                    "propose a date for the final readiness review");
        };
    }

    private Plan accessPlan(CaseContext ctx, Finding f) {
        String first = ctx.employee().firstName();
        AccessRecord r = ACCESS_RULE.recordFor(ctx, f).orElse(null);
        if (r == null) { // the rule owns its id scheme; if it cannot map the finding back, still plan a generic follow-up
            return new Plan("Get the current access status for " + first + " from Access Support (" + f.title() + ")",
                    "Access status for " + ctx.employee().name(), f.title() + ". " + f.detail(),
                    "confirm the state of this account (requested / approved / provisioned / usable)");
        }
        String req = r.requestedOn() == null ? "request date unknown" : "requested " + r.requestedOn().format(SHORT);
        return switch (r.gap()) {
            case AWAITING_APPROVAL -> new Plan(
                    "Chase Access Support for " + first + "'s " + r.system() + " application-owner approval (" + req + ", still pending " + r.latestDate().format(SHORT) + ")",
                    r.system() + " approval for " + ctx.employee().name(),
                    first + "'s " + r.system() + " account was " + req + ". On " + r.latestDate().format(SHORT) + " Access Support wrote: \"" + r.latestQuote() + "\"",
                    "chase the application owner for approval and tell us the expected date");
            case NOT_PROVISIONED -> new Plan(
                    "Ask Access Support to provision " + first + "'s " + r.system() + " account (" + req + ", not provisioned as of " + r.latestDate().format(SHORT) + ")",
                    r.system() + " account for " + ctx.employee().name(),
                    first + "'s " + r.system() + " account was " + req + ". On " + r.latestDate().format(SHORT) + " Access Support wrote: \"" + r.latestQuote() + "\"",
                    "provision the account or tell us what is blocking it");
            case UNCONFIRMED_USE -> new Plan(
                    "Confirm with " + first + " that " + r.system() + " actually works (reported active " + r.latestDate().format(SHORT) + "; successful use not confirmed)",
                    r.system() + " — can " + first + " log in?",
                    "Access Support reported on " + r.latestDate().format(SHORT) + ": \"" + r.latestQuote() + "\" An account only counts as complete once " + first + " has used it successfully.",
                    "confirm that " + first + " has logged in successfully");
            case UNKNOWN, NONE -> new Plan(
                    "Get the current access status for " + first + " from Access Support (last note " + r.latestDate().format(SHORT) + ": \"" + r.latestQuote() + "\")",
                    "Access status for " + ctx.employee().name(),
                    "The last access note for " + first + " is from " + r.latestDate().format(SHORT) + ": \"" + r.latestQuote() + "\". Nothing has been recorded since.",
                    "list the systems requested for " + first + " and the state of each (requested / approved / provisioned / usable)");
        };
    }

    private Plan planFor(CaseContext ctx, Conflict c) {
        String first = ctx.employee().firstName();
        Optional<Claim> rejectedFinal = c.rejected().stream().filter(r -> r.level() == ReadinessLevel.FINAL_READY).findFirst();
        if (rejectedFinal.isPresent()) {
            String open = ctx.facts(FactType.MISSING_INFO).stream().filter(f -> ctx.config().isTechnicalOwner(f.sourceRole()))
                    .map(f -> lowerFirst(f.value())).collect(Collectors.joining("; "));
            String mgr = Optional.ofNullable(ctx.employee().manager()).orElse("the Line Manager");
            return new Plan(
                    "Keep " + first + " at \"" + c.resolvedLevel().label() + "\": plan " + (open.isBlank() ? "the remaining KT" : open)
                            + " with a target date, and align " + mgr + " that onboarding is not closed until technical validation",
                    first + "'s onboarding stays open (" + c.resolvedLevel().label() + ")",
                    "The " + c.winning().source().label() + " classifies " + first + " as " + c.resolvedLevel().label() + " [" + c.winning().evidenceId()
                            + "], while the " + rejectedFinal.get().source().label() + " considers onboarding closed [" + rejectedFinal.get().evidenceId()
                            + "]. Final readiness needs observed execution and technical-owner validation.",
                    "confirm the plan and date for the remaining scenarios and the final validation");
        }
        Claim candidate = c.rejected().stream().filter(r -> r.level().isAbove(c.resolvedLevel()))
                .max(Comparator.comparingInt(r -> r.level().rank())).orElse(c.rejected().getFirst());
        return new Plan(
                "Validate " + first + "'s self-reported \"" + candidate.level().label() + "\" through observed execution (tracker: \"" + c.resolvedLevel().label() + "\")",
                "Readiness validation for " + ctx.employee().name(),
                first + " reports: \"" + candidate.quote() + "\" [" + candidate.evidenceId() + "]. The tracker says " + c.resolvedLevel().label()
                        + ". A self-report cannot change the readiness level without technical-owner validation.",
                "observe " + first + " on the agreed scope and confirm the level");
    }

    static String templateDraft(EmployeeCase e, NextAction a, Plan p, List<String> evidenceIds) {
        String greeting = a.ownerName() != null ? "Hi " + a.ownerName().split(" ")[0] + "," : "Hi " + a.ownerLabel() + " team,";
        return "Subject: [Onboarding " + e.caseId() + "] " + p.subject() + "\n\n"
                + greeting + "\n\n"
                + p.body() + "\n\n"
                + "Could you please " + p.ask() + " by " + a.dueDate().format(LONG) + "?\n\n"
                + "Reference: " + String.join(", ", evidenceIds) + "\n\n"
                + "Thanks,\nPMO / Onboarding Coordinator";
    }

    static String fmt(LocalDate d) {
        return d == null ? "unknown date" : d.format(SHORT);
    }

    private static String lowerFirst(String s) {
        return s == null || s.isEmpty() ? "" : Character.toLowerCase(s.charAt(0)) + s.substring(1);
    }
}
