package al.hackathon.onboarding.inputs;

import java.time.Instant;
import java.util.Map;

/** API form of a stakeholder input (#60 contract). */
public record RoleInput(Long id, String caseId, String role, String authorName, String type, Map<String, Object> payload,
                        String note, String evidenceId, Instant createdAt, Instant acknowledgedAt, String acknowledgedBy) {

    public static String evidenceId(long id) {
        return "EV-IN-" + id;
    }
}
