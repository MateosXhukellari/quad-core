package al.hackathon.onboarding.today;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** #99 JSON contract (comment on #99). Every {@code headline} is at most 80 characters. */
public record Today(LocalDate asOf, Instant lastSeenAt, List<Decide> decide, List<Chase> chase,
                    List<Nudge> suggestedNudges, List<Changed> changed) {

    public enum Why { NEW_EVIDENCE, AI_CHANGED, NO_DECISION_AND_MISMATCH }

    public record Decide(String caseId, String employee, Why why, String headline, String aiLevel, String trackerLevel,
                         String officialLevel, String risk, Instant changedAt) {
    }

    public record Chase(long followUpId, String caseId, String employee, String ownerRole, String ownerLabel, String ownerName,
                        String title, String headline, String status, int waitingDays, boolean overdue) {
    }

    public record Nudge(String caseId, String employee, String actionId, String title, String headline, String ownerRole,
                        String ownerLabel, String priority, LocalDate dueDate) {
    }

    public record Changed(Instant at, String caseId, String kind, String summary) {
    }
}
