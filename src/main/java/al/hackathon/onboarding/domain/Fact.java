package al.hackathon.onboarding.domain;

import java.time.LocalDate;

/**
 * A single structured statement extracted from one evidence item. Output of the Evidence Extractor.
 * Every fact carries the evidenceId it came from and a verbatim quote (max 25 words).
 */
public record Fact(
        String evidenceId,
        String employeeCase,
        FactType factType,
        String subject,
        String value,
        SourceRole sourceRole,
        LocalDate date,
        String quote,
        Confidence confidence,
        FactOrigin origin) {

    public Fact withOrigin(FactOrigin newOrigin) {
        return new Fact(evidenceId, employeeCase, factType, subject, value, sourceRole, date, quote, confidence, newOrigin);
    }

    public Fact asFallback() {
        return new Fact(evidenceId, employeeCase, factType, subject, value, sourceRole, date, quote, Confidence.LOW, FactOrigin.FALLBACK);
    }

    public boolean is(FactType type) {
        return factType == type;
    }
}
