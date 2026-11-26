package al.hackathon.onboarding.ingestion;

import al.hackathon.onboarding.domain.EmployeeCase;
import al.hackathon.onboarding.domain.EvidenceItem;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Agent 1 — Ingestion (deterministic). Loads the tracker and the evidence, normalises dates/names/roles,
 * and links every evidence item to a case. It never corrects data: missing values stay missing.
 */
public interface IngestionAgent {

    List<EmployeeCase> cases();

    Optional<EmployeeCase> findCase(String caseId);

    /** All evidence for a case, including the synthetic tracker-row item, oldest first. */
    List<EvidenceItem> evidenceFor(String caseId);

    List<EvidenceItem> allEvidence();

    /** Ids of the fictional test cases loaded from {@code data/mock/} (#54); empty unless enabled. */
    default Set<String> mockCaseIds() {
        return Set.of();
    }

    /**
     * Problems found while loading (unparseable date, unknown case reference, missing front-matter field, …).
     * Malformed input is reported here and kept where possible — never silently dropped, never an exception.
     */
    List<String> validationProblems();
}
