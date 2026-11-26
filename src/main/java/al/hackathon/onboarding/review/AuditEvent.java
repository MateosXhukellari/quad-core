package al.hackathon.onboarding.review;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** Append-only audit log: analyses, decisions, AI mode. */
@Entity
@Table(name = "audit_event")
public class AuditEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Instant at;

    @Column(nullable = false, length = 120)
    private String actor;

    @Column(length = 16)
    private String caseId;

    @Column(nullable = false, length = 40)
    private String eventType;

    @Column(length = 4000)
    private String details;

    protected AuditEvent() {
    }

    public AuditEvent(Instant at, String actor, String caseId, String eventType, String details) {
        this.at = at;
        this.actor = actor;
        this.caseId = caseId;
        this.eventType = eventType;
        this.details = details;
    }

    public Long getId() { return id; }
    public Instant getAt() { return at; }
    public String getActor() { return actor; }
    public String getCaseId() { return caseId; }
    public String getEventType() { return eventType; }
    public String getDetails() { return details; }
}
