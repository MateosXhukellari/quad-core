package al.hackathon.onboarding.overview;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** {@code GET /api/overview} (#62 contract): the PMO meeting view and the Management dashboard, pre-aggregated. */
public record Overview(
        LocalDate asOf,
        LocalDate since,
        int totalCases,
        Map<String, Integer> byLevel,
        Map<String, Integer> byRisk,
        List<ProjectCount> byProject,
        Map<String, Integer> byMovement,
        List<String> stale,
        List<String> blocked,
        List<String> missingReadinessDate,
        List<String> awaitingDecision,
        ChecklistCompletion checklistCompletion,
        List<OwnerBlockers> blockersByOwnerRole,
        List<ActionLine> upcomingActions,
        Deltas deltas,
        List<Activity> activity) {

    public record ProjectCount(String project, int cases, int highRisk) {
    }

    /** Fractions 0..1 of the 11 checklist items confirmed; {@code overall} = confirmed items / all items. */
    public record ChecklistCompletion(double overall, Map<String, Double> byCase) {
    }

    public record OwnerBlockers(String ownerRole, String ownerLabel, int open, List<ActionLine> top) {
    }

    public record ActionLine(String caseId, String employee, String title, String ownerRole, LocalDate dueDate, boolean overdue,
                             String priority) {
    }

    /**
     * Changes since {@code since}. {@code decisionsMade}, {@code inputsReceived} and {@code resolvedBlockers} count real
     * timestamps (decisions, role inputs of type BLOCKER_RESOLVED). {@code newBlockers} counts HIGH findings whose cited
     * evidence is dated on or after {@code since} (dataset time).
     */
    public record Deltas(int newBlockers, int resolvedBlockers, int decisionsMade, int inputsReceived) {
    }

    /** {@code kind}: input | decision | analysis. */
    public record Activity(Instant at, String kind, String caseId, String actor, String summary) {
    }
}
