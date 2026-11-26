package al.hackathon.onboarding.domain;

import java.time.LocalDate;

/** An email, update, tracker note or tracker row. The body is kept verbatim so quotes can be verified. */
public record EvidenceItem(
        String id,
        EvidenceType type,
        LocalDate date,
        SourceRole fromRole,
        SourceRole toRole,
        String employeeCase,
        String project,
        String inReplyTo,
        String title,
        String body) {

    public String sourceLabel() {
        String to = toRole == SourceRole.UNKNOWN ? "" : " → " + toRole.label();
        return fromRole.label() + to;
    }
}
