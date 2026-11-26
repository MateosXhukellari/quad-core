package al.hackathon.onboarding.domain;

import java.time.LocalDate;
import java.util.Optional;

/**
 * One row of the onboarding tracker, normalised but NOT corrected: a missing project or manager stays empty
 * so the Gap Detector can flag it.
 *
 * @param manager the tracker's "Manager" column; assumed to be the Line Manager (assumption A4)
 */
public record EmployeeCase(
        String caseId,
        String name,
        LocalDate startDate,
        MovementType movement,
        String project,
        String manager,
        String trackerStatus,
        LocalDate lastUpdate) {

    public Optional<String> projectOpt() {
        return Optional.ofNullable(project);
    }

    public Optional<String> managerOpt() {
        return Optional.ofNullable(manager);
    }

    public String firstName() {
        int i = name.indexOf(' ');
        return i > 0 ? name.substring(0, i) : name;
    }

    /** Id of the synthetic evidence item that represents this tracker row. */
    public String trackerEvidenceId() {
        return "TRK-" + caseId;
    }
}
