package al.hackathon.onboarding.inputs;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** JPA row of a stakeholder input (#60). Schema: {@code V2__role_input.sql}. */
@Entity
@Table(name = "role_input")
public class RoleInputEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 16)
    private String caseId;

    @Column(nullable = false, length = 32)
    private String role;

    @Column(nullable = false, length = 120)
    private String authorSub;

    @Column(nullable = false, length = 120)
    private String authorName;

    @Column(nullable = false, length = 32)
    private String type;

    @Column(nullable = false, length = 4000)
    private String payload;

    @Column(length = 1000)
    private String note;

    @Column(nullable = false)
    private Instant createdAt;

    private Instant acknowledgedAt;

    @Column(length = 120)
    private String acknowledgedBy;

    protected RoleInputEntity() {
    }

    public RoleInputEntity(String caseId, String role, String authorSub, String authorName, String type, String payload,
                           String note, Instant createdAt) {
        this.caseId = caseId;
        this.role = role;
        this.authorSub = authorSub;
        this.authorName = authorName;
        this.type = type;
        this.payload = payload;
        this.note = note;
        this.createdAt = createdAt;
    }

    public void acknowledge(String by, Instant at) {
        this.acknowledgedBy = by;
        this.acknowledgedAt = at;
    }

    public Long getId() { return id; }
    public String getCaseId() { return caseId; }
    public String getRole() { return role; }
    public String getAuthorSub() { return authorSub; }
    public String getAuthorName() { return authorName; }
    public String getType() { return type; }
    public String getPayload() { return payload; }
    public String getNote() { return note; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getAcknowledgedAt() { return acknowledgedAt; }
    public String getAcknowledgedBy() { return acknowledgedBy; }
}
