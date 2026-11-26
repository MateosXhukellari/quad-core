package al.hackathon.onboarding.followup;

import al.hackathon.onboarding.domain.Severity;
import al.hackathon.onboarding.domain.SourceRole;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** #97 JSON contract (comment on #97). {@code evidenceId}/{@code resolvedFindingIds}/{@code stillOpenFindingIds}: #98. */
public record FollowUp(
        long id,
        String caseId,
        String employee,
        String actionId,
        List<String> linkedFindingIds,
        String title,
        SourceRole ownerRole,
        String ownerLabel,
        String ownerName,
        String closableBy,
        LocalDate dueDate,
        Severity priority,
        FollowUpStatus status,
        String note,
        String createdBy,
        Instant createdAt,
        Instant updatedAt,
        String doneNote,
        String doneBy,
        Instant doneAt,
        int waitingDays,
        boolean overdue,
        String evidenceId,
        List<String> resolvedFindingIds,
        List<String> stillOpenFindingIds) {
}
