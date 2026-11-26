package al.hackathon.onboarding.readiness;

import al.hackathon.onboarding.config.OnboardingConfig;
import al.hackathon.onboarding.domain.AccessRecord;
import al.hackathon.onboarding.domain.AccessState;
import al.hackathon.onboarding.domain.ChecklistResult;
import al.hackathon.onboarding.domain.ChecklistStatus;
import al.hackathon.onboarding.domain.Confidence;
import al.hackathon.onboarding.domain.Conflict;
import al.hackathon.onboarding.domain.EvidenceRef;
import al.hackathon.onboarding.domain.Fact;
import al.hackathon.onboarding.domain.FactOrigin;
import al.hackathon.onboarding.domain.FactType;
import al.hackathon.onboarding.domain.Finding;
import al.hackathon.onboarding.domain.FindingType;
import al.hackathon.onboarding.domain.ReadinessAssessment;
import al.hackathon.onboarding.domain.ReadinessLevel;
import al.hackathon.onboarding.domain.SourceRole;
import al.hackathon.onboarding.rules.CaseContext;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Agent 5 — Readiness Assessor (rules; an LLM may only rewrite the rationale). Produces a SUGGESTION, never a
 * decision — the coordinator accepts or overrides it through {@link al.hackathon.onboarding.review.HumanReview}.
 *
 * <p>Inputs: case context, Gap Detector findings, resolved conflicts, checklist results. Output: suggested level,
 * confidence, basis, supporting / contradicting / missing evidence, the rules applied (R1–R7) and a template rationale.
 * <ol>
 *   <li>Missing project (→ role unknown) → CANNOT_ASSESS.</li>
 *   <li>"Blocked" with no stated blocker and no independent evidence → CANNOT_ASSESS.</li>
 *   <li>Base level = conflict resolution if any, else the most authoritative readiness claim
 *       (tracker status included as a PMO_TRACKER claim); none → CANNOT_ASSESS.</li>
 *   <li>Base confidence from the source's authority: technical owner HIGH, ≥ 40 MEDIUM, else LOW.</li>
 *   <li>Cap: any required system not USABLE → at most SUPPORTED_EXECUTION.</li>
 *   <li>Cap: FINAL_READY without technical-owner validation → at most READY_WITH_SUPPORT.</li>
 *   <li>Confidence −1 each for: stale status, no KT evidence, unverified status, unresolved conflict.</li>
 * </ol>
 */
@Component
public class RuleBasedReadinessAssessor implements ReadinessAssessor {

    @Override
    public ReadinessAssessment assess(CaseContext ctx, List<Finding> findings, List<Conflict> conflicts,
                                      List<ChecklistResult> checklist) {
        List<String> rules = new ArrayList<>();
        List<String> missing = missingEvidence(ctx, findings, checklist);

        if (has(findings, FindingType.MISSING_PROJECT)) {
            rules.add("R1 Missing project/role → Cannot Assess");
            return cannotAssess(ctx, "Project and exact role are not confirmed, so there is no agreed scope to assess against.",
                    rules, missing);
        }
        boolean blockedUnexplained = findings.stream()
                .anyMatch(f -> f.type() == FindingType.UNVERIFIED_STATUS && "BLOCKED".equals(f.qualifier()));
        if (blockedUnexplained && ctx.evidencedReadinessClaims().isEmpty()) {
            rules.add("R2 Blocked without reason or KT evidence → Cannot Assess");
            return cannotAssess(ctx, "The tracker says Blocked but nothing explains the blocker and no KT evidence exists.",
                    rules, missing);
        }

        Optional<Conflict> conflict = conflicts.stream().findFirst();
        ReadinessLevel level;
        SourceRole basisRole;
        String basisEvidence;
        if (conflict.isPresent()) {
            level = conflict.get().resolvedLevel();
            basisRole = conflict.get().winning().source();
            basisEvidence = conflict.get().winning().evidenceId();
            rules.add("R3 Base = conflict resolution (" + basisRole.label() + ")");
        } else {
            Optional<Fact> best = ctx.facts(FactType.READINESS_CLAIM).stream()
                    .filter(f -> ReadinessLevel.parse(f.value()).isPresent())
                    .max(Comparator.comparingInt((Fact f) -> ctx.config().weight(OnboardingConfig.TECHNICAL_READINESS, f.sourceRole()))
                            .thenComparing(Fact::date));
            if (best.isEmpty()) {
                rules.add("R3 No readiness claim in tracker or evidence → Cannot Assess");
                return cannotAssess(ctx, "Neither the tracker status (\"" + ctx.employee().trackerStatus()
                        + "\") nor any evidence states a readiness level.", rules, missing);
            }
            level = ReadinessLevel.parse(best.get().value()).orElseThrow();
            basisRole = best.get().sourceRole();
            basisEvidence = best.get().evidenceId();
            rules.add("R3 Base = most authoritative claim (" + basisRole.label() + ")");
        }

        int weight = ctx.config().weight(OnboardingConfig.TECHNICAL_READINESS, basisRole);
        Confidence confidence = ctx.config().isTechnicalOwner(basisRole) ? Confidence.HIGH
                : weight >= 40 ? Confidence.MEDIUM : Confidence.LOW;

        boolean accessIncomplete = ctx.access().stream()
                .anyMatch(r -> !r.isComplete() && !(r.selfReportedOnly() && r.reached() == AccessState.USABLE));
        if (accessIncomplete && level.isAbove(ReadinessLevel.SUPPORTED_EXECUTION)) {
            rules.add("R5 Access not usable → capped at Supported Execution (was " + level.label() + ")");
            level = ReadinessLevel.SUPPORTED_EXECUTION;
        } else if (accessIncomplete) {
            rules.add("R5 Access not usable → cap Supported Execution (no effect at " + level.label() + ")");
        }
        boolean techValidatedFinal = ctx.evidencedReadinessClaims().stream()
                .anyMatch(f -> "FINAL_READY".equals(f.value()) && ctx.config().isTechnicalOwner(f.sourceRole()));
        if (level == ReadinessLevel.FINAL_READY && !techValidatedFinal) {
            rules.add("R6 No technical-owner validation → capped at Ready with Support");
            level = ReadinessLevel.READY_WITH_SUPPORT;
        }

        for (FindingType penalty : List.of(FindingType.STALE_STATUS, FindingType.NO_KT_EVIDENCE, FindingType.UNVERIFIED_STATUS)) {
            if (has(findings, penalty)) {
                confidence = confidence.lower();
                rules.add("R7 " + penalty.label() + " → confidence lowered");
            }
        }
        if (conflict.map(Conflict::requiresHuman).orElse(false)) {
            confidence = confidence.lower();
            rules.add("R7 Unresolved conflict → confidence lowered");
        }

        ReadinessLevel finalLevel = level;
        List<EvidenceRef> supporting = new ArrayList<>();
        List<EvidenceRef> contradicting = new ArrayList<>();
        for (Fact f : ctx.facts(FactType.READINESS_CLAIM)) {
            ReadinessLevel claimed = ReadinessLevel.parse(f.value()).orElse(null);
            if (claimed == null) {
                continue;
            }
            (claimed == finalLevel ? supporting : contradicting).add(EvidenceRef.of(f));
        }
        ctx.facts(FactType.MISSING_INFO).stream()
                .filter(f -> ctx.config().isTechnicalOwner(f.sourceRole()))
                .forEach(f -> supporting.add(EvidenceRef.of(f)));
        for (AccessRecord r : ctx.access()) {
            if (!r.isComplete() && !r.selfReportedOnly()) {
                ctx.facts(FactType.ACCESS_STATE).stream()
                        .filter(f -> f.subject().equalsIgnoreCase(r.system()) && f.date().equals(r.latestDate()))
                        .findFirst().ifPresent(f -> supporting.add(EvidenceRef.of(f)));
            }
        }

        String basis = finalLevel.label() + " — based on " + basisRole.label() + " [" + basisEvidence + "]"
                + (conflict.isPresent() ? " after resolving a conflict" : "");
        ReadinessAssessment a = new ReadinessAssessment(finalLevel, confidence, basis, dedupe(supporting), dedupe(contradicting),
                missing, rules, null, null);
        return a.withRationale(templateRationale(ctx, a, conflict.orElse(null)), FactOrigin.RULE);
    }

    private ReadinessAssessment cannotAssess(CaseContext ctx, String basis, List<String> rules, List<String> missing) {
        List<EvidenceRef> contradicting = ctx.facts(FactType.READINESS_CLAIM).stream().map(EvidenceRef::of).toList();
        ReadinessAssessment a = new ReadinessAssessment(ReadinessLevel.CANNOT_ASSESS, Confidence.LOW, basis,
                List.of(new EvidenceRef(ctx.trackerId(), "Status: " + ctx.employee().trackerStatus(), "PMO Tracker · " + ctx.employee().lastUpdate())),
                contradicting, missing, rules, null, null);
        return a.withRationale(templateRationale(ctx, a, null), FactOrigin.RULE);
    }

    static List<String> missingEvidence(CaseContext ctx, List<Finding> findings, List<ChecklistResult> checklist) {
        List<String> missing = new ArrayList<>();
        if (has(findings, FindingType.MISSING_PROJECT)) missing.add("Project assignment and exact role");
        if (has(findings, FindingType.MISSING_MANAGER)) missing.add("Line Manager");
        findings.stream().filter(f -> f.type() == FindingType.UNVERIFIED_STATUS && "BLOCKED".equals(f.qualifier()))
                .findFirst().ifPresent(f -> missing.add("Reason, owner and expected resolution of the blocker"));
        if (has(findings, FindingType.UNANSWERED_REQUEST)) missing.add("Technical Manager's reply (role, KT owner, readiness date)");
        ctx.access().stream().filter(r -> !r.isComplete())
                .forEach(r -> missing.add("Confirmation that " + r.system() + " is usable"
                        + (r.selfReportedOnly() ? " (only self-reported)" : "")));
        for (ChecklistResult c : checklist) {
            if (c.status() == ChecklistStatus.CONFIRMED) {
                continue;
            }
            switch (c.itemId()) {
                case "C07" -> missing.add("Observed execution evidence from the Technical Lead / KT owner");
                case "C08" -> missing.add("Expected readiness date");
                case "C09" -> missing.add("Technical-owner validation of final readiness");
                default -> { }
            }
        }
        return missing.stream().distinct().toList();
    }

    static String templateRationale(CaseContext ctx, ReadinessAssessment a, Conflict conflict) {
        String name = ctx.employee().firstName();
        if (a.suggestedLevel() == ReadinessLevel.CANNOT_ASSESS) {
            return "Cannot assess " + name + ": " + a.basis() + " [" + ctx.trackerId() + "] Most important missing evidence: "
                    + (a.missingEvidence().isEmpty() ? "any KT evidence" : a.missingEvidence().getFirst().toLowerCase(Locale.ROOT)) + ".";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Suggested ").append(a.suggestedLevel().label()).append(" for ").append(name).append(" (")
                .append(a.confidence().name().toLowerCase(Locale.ROOT)).append(" confidence): ").append(a.basis()).append('.');
        if (conflict != null) {
            sb.append(" Conflicting claims were resolved by source authority (").append(conflict.rejected().stream()
                    .map(r -> r.source().label() + " [" + r.evidenceId() + "] rejected").reduce((x, y) -> x + ", " + y).orElse("")).append(").");
        }
        List<String> lowering = a.rulesApplied().stream().filter(r -> r.startsWith("R5 Access not usable → capped") || r.startsWith("R7") || r.startsWith("R6"))
                .map(r -> r.substring(3)).toList();
        if (!lowering.isEmpty()) {
            sb.append(" Adjustments: ").append(String.join("; ", lowering)).append('.');
        }
        if (!a.missingEvidence().isEmpty()) {
            sb.append(" Most important missing evidence: ").append(a.missingEvidence().getFirst().toLowerCase(Locale.ROOT)).append('.');
        }
        return sb.toString();
    }

    private static boolean has(List<Finding> findings, FindingType type) {
        return findings.stream().anyMatch(f -> f.type() == type);
    }

    private static List<EvidenceRef> dedupe(List<EvidenceRef> refs) {
        List<EvidenceRef> out = new ArrayList<>();
        for (EvidenceRef r : refs) {
            if (out.stream().noneMatch(o -> o.evidenceId().equals(r.evidenceId()) && o.quote().equals(r.quote()))) {
                out.add(r);
            }
        }
        return out;
    }
}
