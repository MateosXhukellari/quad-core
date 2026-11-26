package al.hackathon.onboarding.domain;

import java.time.LocalDate;

/** One source's claim about a subject, with its authority weight. */
public record Claim(
        ReadinessLevel level,
        SourceRole source,
        int weight,
        LocalDate date,
        String evidenceId,
        String quote) {
}
