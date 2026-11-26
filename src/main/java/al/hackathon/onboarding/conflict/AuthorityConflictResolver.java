package al.hackathon.onboarding.conflict;

import al.hackathon.onboarding.config.OnboardingConfig;
import al.hackathon.onboarding.domain.Claim;
import al.hackathon.onboarding.domain.Conflict;
import al.hackathon.onboarding.domain.Fact;
import al.hackathon.onboarding.domain.FactType;
import al.hackathon.onboarding.domain.ReadinessLevel;
import al.hackathon.onboarding.domain.Severity;
import al.hackathon.onboarding.rules.CaseContext;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Agent 4 — Conflict Resolver. RULES decide (source-authority matrix → newer evidence → human); the LLM only
 * explains afterwards ({@link ConflictExplainer}, which also owns the deterministic template).
 *
 * <ol>
 *   <li>Collect READINESS_CLAIM facts (one per evidence item; the tracker status counts as a PMO_TRACKER claim).</li>
 *   <li>If they name more than one level → conflict.</li>
 *   <li>Winner = highest authority weight; on equal weight the newer evidence wins.</li>
 *   <li>Guardrail: a FINAL_READY claim can only win if it comes from a technical owner.</li>
 *   <li>Equal weight and equal date with different levels → {@code requiresHuman}.</li>
 *   <li>Severity HIGH if a rejected claim says FINAL_READY (premature closure) or is ≥ 2 levels away; else MEDIUM.</li>
 * </ol>
 */
@Component
public class AuthorityConflictResolver implements ConflictResolver {

    @Override
    public List<Conflict> resolve(CaseContext ctx) {
        OnboardingConfig config = ctx.config();
        Map<String, Fact> perEvidence = new LinkedHashMap<>();
        for (Fact f : ctx.facts(FactType.READINESS_CLAIM)) {
            if (ReadinessLevel.parse(f.value()).isEmpty()) {
                continue;
            }
            Fact existing = perEvidence.get(f.evidenceId());
            if (existing == null || "technical readiness".equalsIgnoreCase(f.subject())) {
                perEvidence.put(f.evidenceId(), f);
            }
        }
        List<Claim> claims = perEvidence.values().stream()
                .map(f -> new Claim(ReadinessLevel.parse(f.value()).orElseThrow(), f.sourceRole(),
                        config.weight(OnboardingConfig.TECHNICAL_READINESS, f.sourceRole()), f.date(), f.evidenceId(), f.quote()))
                .sorted(Comparator.comparingInt(Claim::weight).reversed().thenComparing(Claim::date, Comparator.reverseOrder()))
                .toList();
        if (claims.stream().map(Claim::level).distinct().count() < 2) {
            return List.of();
        }

        List<String> rules = new ArrayList<>();
        Claim winner = claims.getFirst();
        if (winner.level() == ReadinessLevel.FINAL_READY && !config.isTechnicalOwner(winner.source())) {
            Claim rejectedFinal = winner;
            winner = claims.stream().filter(c -> c.level() != ReadinessLevel.FINAL_READY).findFirst().orElse(winner);
            rules.add("Final readiness requires technical-owner validation — " + rejectedFinal.source().label() + " cannot close it");
        }
        Claim w = winner;
        boolean requiresHuman = claims.stream().anyMatch(c -> c != w && c.level() != w.level()
                && c.weight() == w.weight() && c.date().equals(w.date()));
        boolean tieBrokenByDate = claims.stream().anyMatch(c -> c != w && c.level() != w.level()
                && c.weight() == w.weight() && c.date().isBefore(w.date()));

        rules.addFirst("Authority (technical readiness): " + claims.stream()
                .map(c -> c.source().label() + " " + c.weight()).distinct().collect(Collectors.joining(" > ")));
        if (tieBrokenByDate) {
            rules.add("Equal authority: newer evidence wins");
        }
        if (requiresHuman) {
            rules.add("Equal authority and date: UNRESOLVED — coordinator must decide");
        }

        List<Claim> supporting = claims.stream().filter(c -> c != w && c.level() == w.level()).toList();
        List<Claim> rejected = claims.stream().filter(c -> c.level() != w.level()).toList();
        boolean premature = rejected.stream().anyMatch(c -> c.level() == ReadinessLevel.FINAL_READY);
        boolean farApart = rejected.stream().anyMatch(c -> Math.abs(c.level().rank() - w.level().rank()) >= 2);
        Severity severity = premature || farApart || requiresHuman ? Severity.HIGH : Severity.MEDIUM;

        return List.of(new Conflict(ctx.caseId() + "-CONFLICT-READINESS", ctx.caseId(), OnboardingConfig.TECHNICAL_READINESS,
                "Technical readiness", w.level(), w, supporting, rejected, String.join("; ", rules), severity,
                requiresHuman, note(ctx, w, rejected), null, null));
    }

    private static String note(CaseContext ctx, Claim winner, List<Claim> rejected) {
        List<String> parts = new ArrayList<>();
        if (rejected.stream().anyMatch(c -> c.level() == ReadinessLevel.FINAL_READY)) {
            parts.add("Do not close onboarding: final readiness requires observed execution and technical-owner validation.");
            ctx.facts(FactType.MISSING_INFO).stream()
                    .filter(f -> ctx.config().isTechnicalOwner(f.sourceRole()))
                    .forEach(f -> parts.add("Still open per " + f.sourceRole().label() + ": \"" + f.quote() + "\" [" + f.evidenceId() + "]"));
        } else {
            rejected.stream().filter(c -> c.level().isAbove(winner.level()))
                    .max(Comparator.comparingInt(c -> c.level().rank()))
                    .ifPresent(c -> parts.add("Candidate for " + c.level().label() + " (claimed by " + c.source().label()
                            + ") — pending Technical Lead validation."));
        }
        return String.join(" ", parts);
    }
}
