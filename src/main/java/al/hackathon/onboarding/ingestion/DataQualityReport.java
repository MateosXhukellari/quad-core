package al.hackathon.onboarding.ingestion;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * What the Ingestion Agent found wrong with the input files (bad dates, unknown case references, missing
 * front-matter fields, …). Data is never silently fixed or dropped; this report makes the problems visible.
 * Note: deliberate business gaps (missing project/manager, stale status) are NOT listed here — they are
 * findings of the Gap Detector. This report is about malformed input.
 *
 * @param casesLoaded    tracker rows loaded
 * @param evidenceLoaded evidence items loaded (emails/updates/notes, excluding the synthetic tracker rows)
 */
public record DataQualityReport(int casesLoaded, int evidenceLoaded, List<String> problems) {

    public DataQualityReport {
        problems = List.copyOf(problems);
    }

    public static DataQualityReport of(IngestionAgent ingestion) {
        int evidence = (int) ingestion.allEvidence().stream()
                .filter(e -> e.type() != al.hackathon.onboarding.domain.EvidenceType.TRACKER_ROW)
                .count();
        return new DataQualityReport(ingestion.cases().size(), evidence, ingestion.validationProblems());
    }

    @JsonProperty("problemCount")
    public int problemCount() {
        return problems.size();
    }

    @JsonProperty("clean")
    public boolean clean() {
        return problems.isEmpty();
    }
}
