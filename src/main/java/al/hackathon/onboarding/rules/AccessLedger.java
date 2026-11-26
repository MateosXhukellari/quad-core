package al.hackathon.onboarding.rules;

import al.hackathon.onboarding.config.OnboardingConfig;
import al.hackathon.onboarding.domain.AccessRecord;
import al.hackathon.onboarding.domain.AccessSignal;
import al.hackathon.onboarding.domain.AccessState;
import al.hackathon.onboarding.domain.Fact;
import al.hackathon.onboarding.domain.FactType;
import al.hackathon.onboarding.domain.SourceRole;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Folds ACCESS_STATE facts into one {@link AccessRecord} per system. The latest statement wins; on the same date
 * the more authoritative source (ACCESS_STATE column of the authority matrix) wins. Life-cycle states only move forward.
 */
public final class AccessLedger {

    private AccessLedger() {
    }

    public static List<AccessRecord> build(List<Fact> facts, OnboardingConfig config) {
        Map<String, List<Fact>> bySystem = new LinkedHashMap<>();
        facts.stream()
                .filter(f -> f.factType() == FactType.ACCESS_STATE && AccessSignal.parse(f.value()).isPresent())
                .forEach(f -> bySystem.computeIfAbsent(f.subject().trim().toLowerCase(Locale.ROOT), k -> new ArrayList<>()).add(f));

        List<AccessRecord> records = new ArrayList<>();
        for (List<Fact> all : bySystem.values()) {
            // #60: an employee's own "it works" is the lowest authority. It completes access only once an official source
            // has reached at least PROVISIONED; before that (e.g. still awaiting approval) the official facts decide.
            List<Fact> official = all.stream().filter(f -> f.sourceRole() != SourceRole.EMPLOYEE).toList();
            boolean officialProvisioned = official.stream()
                    .map(f -> AccessSignal.parse(f.value()).orElseThrow().reached())
                    .anyMatch(s -> s.compareTo(AccessState.PROVISIONED) >= 0);
            List<Fact> group = new ArrayList<>(official.isEmpty() || officialProvisioned ? all : official);
            group.sort(Comparator.comparing(Fact::date)
                    .thenComparing(f -> config.weight(OnboardingConfig.ACCESS_STATE, f.sourceRole())));
            Fact latest = group.getLast();
            AccessSignal latestSignal = AccessSignal.parse(latest.value()).orElseThrow();
            AccessState reached = group.stream()
                    .map(f -> AccessSignal.parse(f.value()).orElseThrow().reached())
                    .max(Comparator.naturalOrder())
                    .orElse(AccessState.REQUESTED);
            LocalDate requestedOn = group.stream()
                    .filter(f -> AccessSignal.parse(f.value()).orElseThrow() == AccessSignal.REQUESTED)
                    .map(Fact::date).min(Comparator.naturalOrder()).orElse(null);
            boolean selfOnly = all.stream().allMatch(f -> f.sourceRole() == SourceRole.EMPLOYEE);
            records.add(new AccessRecord(latest.subject(), requestedOn, reached, latestSignal, latestSignal.gap(),
                    latest.sourceRole(), latest.date(), latest.quote(), selfOnly,
                    all.stream().map(Fact::evidenceId).distinct().toList()));
        }
        return List.copyOf(records);
    }
}
