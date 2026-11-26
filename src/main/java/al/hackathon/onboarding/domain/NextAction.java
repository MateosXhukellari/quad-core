package al.hackathon.onboarding.domain;

import java.time.LocalDate;
import java.util.List;

/**
 * A follow-up proposed by the Next-Action Planner. The owner always comes from the owner-mapping table;
 * the draft message is never sent automatically.
 */
public record NextAction(
        String id,
        String caseId,
        String employeeName,
        String action,
        SourceRole ownerRole,
        String ownerLabel,
        String ownerName,
        LocalDate dueDate,
        Severity priority,
        List<String> linkedFindingIds,
        String draftMessage,
        FactOrigin draftOrigin) {

    public boolean ownerNameUnknown() {
        return ownerName == null;
    }

    public String ownerDisplay() {
        return ownerName == null ? ownerLabel + " (owner name unknown)" : ownerLabel + " — " + ownerName;
    }

    public NextAction withDraft(String text, FactOrigin origin) {
        return new NextAction(id, caseId, employeeName, action, ownerRole, ownerLabel, ownerName, dueDate, priority,
                linkedFindingIds, text, origin);
    }
}
