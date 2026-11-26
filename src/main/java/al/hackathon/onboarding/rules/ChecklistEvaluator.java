package al.hackathon.onboarding.rules;

import al.hackathon.onboarding.config.OnboardingConfig;
import al.hackathon.onboarding.domain.AccessRecord;
import al.hackathon.onboarding.domain.ChecklistResult;
import al.hackathon.onboarding.domain.ChecklistStatus;
import al.hackathon.onboarding.domain.Fact;
import al.hackathon.onboarding.domain.FactType;
import al.hackathon.onboarding.domain.Finding;
import al.hackathon.onboarding.domain.FindingType;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * Scores an employee against the 11-item checklist (Starter Pack §6) as CONFIRMED / MISSING / UNKNOWN.
 * CONFIRMED needs evidence; MISSING means evidence shows it is absent; UNKNOWN means nobody has recorded it.
 * An employee's self-report alone never makes an item CONFIRMED.
 */
@Component
public class ChecklistEvaluator {

    public List<ChecklistResult> evaluate(CaseContext ctx, List<Finding> findings) {
        List<ChecklistResult> out = new ArrayList<>();
        for (OnboardingConfig.ChecklistItem item : ctx.config().checklist()) {
            out.add(switch (item.id()) {
                case "C01" -> c01(ctx, item);
                case "C02" -> c02(ctx, item);
                case "C03" -> c03(ctx, item);
                case "C04" -> c04(ctx, item);
                case "C05" -> c05(ctx, item);
                case "C06" -> c06(ctx, item);
                case "C07" -> c07(ctx, item);
                case "C08" -> c08(ctx, item);
                case "C09" -> c09(ctx, item);
                case "C10" -> c10(ctx, item);
                case "C11" -> c11(ctx, item, findings);
                default -> result(item, ChecklistStatus.UNKNOWN, "No rule for this item", List.of());
            });
        }
        return out;
    }

    private static ChecklistResult result(OnboardingConfig.ChecklistItem item, ChecklistStatus s, String note, List<String> ev) {
        return new ChecklistResult(item.id(), item.label(), s, note, ev);
    }

    private ChecklistResult c01(CaseContext ctx, OnboardingConfig.ChecklistItem item) {
        boolean ok = ctx.employee().startDate() != null
                && ctx.employee().movement() != al.hackathon.onboarding.domain.MovementType.UNKNOWN;
        return result(item, ok ? ChecklistStatus.CONFIRMED : ChecklistStatus.MISSING,
                ok ? ctx.employee().movement().label() + ", start " + ctx.employee().startDate() : "Start date or movement type missing",
                List.of(ctx.trackerId()));
    }

    private ChecklistResult c02(CaseContext ctx, OnboardingConfig.ChecklistItem item) {
        if (ctx.employee().project() == null) {
            return result(item, ChecklistStatus.MISSING, "No project in tracker", List.of(ctx.trackerId()));
        }
        return result(item, ChecklistStatus.UNKNOWN, "Project " + ctx.employee().project() + " recorded; exact role not recorded anywhere",
                List.of(ctx.trackerId()));
    }

    private ChecklistResult c03(CaseContext ctx, OnboardingConfig.ChecklistItem item) {
        if (ctx.employee().manager() == null) {
            return result(item, ChecklistStatus.MISSING, "No manager in tracker", List.of(ctx.trackerId()));
        }
        List<String> techOwnerEvidence = ctx.facts().stream()
                .filter(f -> ctx.config().isTechnicalOwner(f.sourceRole()))
                .map(Fact::evidenceId).distinct().toList();
        if (!techOwnerEvidence.isEmpty()) {
            List<String> ev = new ArrayList<>(List.of(ctx.trackerId()));
            ev.addAll(techOwnerEvidence);
            return result(item, ChecklistStatus.CONFIRMED, "Manager " + ctx.employee().manager() + "; technical owner active in evidence", ev);
        }
        return result(item, ChecklistStatus.UNKNOWN, "Manager " + ctx.employee().manager() + " known; Technical Lead / KT owner not recorded",
                List.of(ctx.trackerId()));
    }

    private ChecklistResult c04(CaseContext ctx, OnboardingConfig.ChecklistItem item) {
        // Systems count as "identified" only when named by an authoritative access source (PM / Access Support).
        List<AccessRecord> official = ctx.access().stream()
                .filter(r -> r.evidenceIds().stream().map(ctx::evidenceById)
                        .anyMatch(e -> e != null && ctx.config().weight(OnboardingConfig.ACCESS_STATE, e.fromRole()) >= 60))
                .toList();
        if (official.isEmpty() && !ctx.access().isEmpty() && ctx.access().stream().noneMatch(AccessRecord::selfReportedOnly)) {
            return result(item, ChecklistStatus.UNKNOWN, "Access mentioned (\"" + ctx.access().getFirst().latestQuote()
                    + "\") but the systems are not named", ctx.access().getFirst().evidenceIds());
        }
        if (!official.isEmpty()) {
            return result(item, ChecklistStatus.CONFIRMED,
                    "Systems: " + String.join(", ", official.stream().map(AccessRecord::system).toList()),
                    official.stream().flatMap(r -> r.evidenceIds().stream()).distinct().toList());
        }
        return result(item, ChecklistStatus.UNKNOWN, selfOnlyNote(ctx, "No list of required systems recorded"), selfEvidence(ctx));
    }

    private ChecklistResult c05(CaseContext ctx, OnboardingConfig.ChecklistItem item) {
        List<AccessRecord> official = ctx.access().stream().filter(r -> !r.selfReportedOnly()).toList();
        if (official.isEmpty()) {
            return result(item, ChecklistStatus.UNKNOWN, selfOnlyNote(ctx, "No access requests recorded"), selfEvidence(ctx));
        }
        long stale = official.stream().filter(r -> r.latestDate().isBefore(ctx.referenceDate().minusDays(ctx.props().staleDays()))).count();
        List<String> ev = official.stream().flatMap(r -> r.evidenceIds().stream()).distinct().toList();
        if (stale > 0) {
            return result(item, ChecklistStatus.MISSING, "Access status not tracked since " + official.getFirst().latestDate(), ev);
        }
        return result(item, ChecklistStatus.CONFIRMED, "Requests submitted and status reported by " + official.getFirst().latestSource().label(), ev);
    }

    private ChecklistResult c06(CaseContext ctx, OnboardingConfig.ChecklistItem item) {
        List<Fact> tech = techOwnerReadiness(ctx);
        if (!tech.isEmpty()) {
            return result(item, ChecklistStatus.CONFIRMED, "KT activities reported by " + tech.getFirst().sourceRole().label(),
                    tech.stream().map(Fact::evidenceId).distinct().toList());
        }
        boolean ktOwnerRequested = ctx.facts(FactType.REQUEST).stream()
                .anyMatch(f -> f.subject().toLowerCase(Locale.ROOT).contains("kt owner"));
        if (ktOwnerRequested) {
            return result(item, ChecklistStatus.MISSING, "KT owner not yet assigned (request unanswered)",
                    ctx.facts(FactType.REQUEST).stream().map(Fact::evidenceId).distinct().toList());
        }
        return result(item, ChecklistStatus.UNKNOWN, "No agreed KT topics recorded", List.of());
    }

    private ChecklistResult c07(CaseContext ctx, OnboardingConfig.ChecklistItem item) {
        List<Fact> tech = techOwnerReadiness(ctx);
        if (!tech.isEmpty()) {
            return result(item, ChecklistStatus.CONFIRMED, "Observed execution reported by " + tech.getFirst().sourceRole().label(),
                    tech.stream().map(Fact::evidenceId).distinct().toList());
        }
        List<Fact> other = ctx.evidencedReadinessClaims();
        if (!other.isEmpty()) {
            return result(item, ChecklistStatus.UNKNOWN, "Only " + other.getFirst().sourceRole().label()
                    + " statements; no technical-owner observation", other.stream().map(Fact::evidenceId).distinct().toList());
        }
        boolean ktImplied = !NoKtEvidenceRule.PRE_KT_STATUSES.contains(String.valueOf(ctx.employee().trackerStatus()).toLowerCase(Locale.ROOT));
        return result(item, ktImplied ? ChecklistStatus.MISSING : ChecklistStatus.UNKNOWN,
                ktImplied ? "Tracker implies KT but no execution evidence exists" : "KT not started yet", List.of(ctx.trackerId()));
    }

    private ChecklistResult c08(CaseContext ctx, OnboardingConfig.ChecklistItem item) {
        List<String> ev = ctx.facts().stream()
                .filter(f -> f.subject().toLowerCase(Locale.ROOT).contains("readiness date"))
                .map(Fact::evidenceId).distinct().toList();
        return result(item, ChecklistStatus.MISSING,
                ev.isEmpty() ? "No expected readiness date in tracker or evidence" : "Evidence confirms no readiness date yet",
                ev.isEmpty() ? List.of(ctx.trackerId()) : ev);
    }

    private ChecklistResult c09(CaseContext ctx, OnboardingConfig.ChecklistItem item) {
        List<Fact> finalByTech = techOwnerReadiness(ctx).stream().filter(f -> "FINAL_READY".equals(f.value())).toList();
        if (!finalByTech.isEmpty()) {
            return result(item, ChecklistStatus.CONFIRMED, "Final readiness validated by technical owner",
                    finalByTech.stream().map(Fact::evidenceId).toList());
        }
        return result(item, ChecklistStatus.MISSING, "No technical-owner validation of final readiness", List.of());
    }

    private ChecklistResult c10(CaseContext ctx, OnboardingConfig.ChecklistItem item) {
        List<Fact> docs = ctx.facts(FactType.DOC_LOCATION);
        if (!docs.isEmpty()) {
            return result(item, ChecklistStatus.CONFIRMED, "Folder reference: " + docs.getFirst().value() + " (reference only, not copied)",
                    docs.stream().map(Fact::evidenceId).distinct().toList());
        }
        return result(item, ChecklistStatus.MISSING, "No KT document or project-folder location recorded", List.of());
    }

    private ChecklistResult c11(CaseContext ctx, OnboardingConfig.ChecklistItem item, List<Finding> findings) {
        if (findings.stream().anyMatch(f -> f.type() == FindingType.UNVERIFIED_STATUS && "BLOCKED".equals(f.qualifier()))) {
            return result(item, ChecklistStatus.MISSING, "Blocked, but the blocker has no reason or owner", List.of(ctx.trackerId()));
        }
        if (!findings.isEmpty()) {
            return result(item, ChecklistStatus.UNKNOWN, findings.size() + " open issue(s); owners proposed by the copilot, closure not yet confirmed",
                    findings.stream().flatMap(f -> f.evidenceIds().stream()).distinct().toList());
        }
        return result(item, ChecklistStatus.CONFIRMED, "No open blockers detected", List.of(ctx.trackerId()));
    }

    private static List<Fact> techOwnerReadiness(CaseContext ctx) {
        return ctx.evidencedReadinessClaims().stream().filter(f -> ctx.config().isTechnicalOwner(f.sourceRole())).toList();
    }

    private static String selfOnlyNote(CaseContext ctx, String fallback) {
        return ctx.access().stream().anyMatch(AccessRecord::selfReportedOnly)
                ? "Only the employee's self-report (\"" + ctx.access().getFirst().latestQuote() + "\") — not confirmed by Access Support"
                : fallback;
    }

    private static List<String> selfEvidence(CaseContext ctx) {
        return ctx.access().stream().filter(AccessRecord::selfReportedOnly).flatMap(r -> r.evidenceIds().stream()).distinct().toList();
    }
}
