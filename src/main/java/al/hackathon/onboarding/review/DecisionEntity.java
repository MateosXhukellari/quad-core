package al.hackathon.onboarding.review;

import al.hackathon.onboarding.domain.Confidence;
import al.hackathon.onboarding.domain.CoordinatorDecision;
import al.hackathon.onboarding.domain.DecisionType;
import al.hackathon.onboarding.domain.ReadinessLevel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;

/** JPA persistence form of {@link CoordinatorDecision}. */
@Entity
@Table(name = "coordinator_decision", indexes = @Index(name = "idx_decision_case", columnList = "caseId"))
public class DecisionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 16)
    private String caseId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private DecisionType decisionType;

    /** Official level after this decision; null for REQUEST_INFO. */
    @Enumerated(EnumType.STRING)
    @Column(length = 32)
    private ReadinessLevel decidedLevel;

    @Column(length = 2000)
    private String reason;

    @Column(nullable = false, length = 120)
    private String decidedBy;

    @Column(nullable = false)
    private Instant decidedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ReadinessLevel aiSuggestedLevel;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Confidence aiConfidence;

    @Column(length = 4000)
    private String aiSnapshot;

    @Column(length = 64)
    private String trackerStatusAtDecision;

    protected DecisionEntity() {
    }

    public DecisionEntity(String caseId, DecisionType decisionType, ReadinessLevel decidedLevel, String reason,
                               String decidedBy, Instant decidedAt, ReadinessLevel aiSuggestedLevel, Confidence aiConfidence,
                               String aiSnapshot, String trackerStatusAtDecision) {
        this.caseId = caseId;
        this.decisionType = decisionType;
        this.decidedLevel = decidedLevel;
        this.reason = reason;
        this.decidedBy = decidedBy;
        this.decidedAt = decidedAt;
        this.aiSuggestedLevel = aiSuggestedLevel;
        this.aiConfidence = aiConfidence;
        this.aiSnapshot = aiSnapshot;
        this.trackerStatusAtDecision = trackerStatusAtDecision;
    }

    public Long getId() { return id; }
    public String getCaseId() { return caseId; }
    public DecisionType getDecisionType() { return decisionType; }
    public ReadinessLevel getDecidedLevel() { return decidedLevel; }
    public String getReason() { return reason; }
    public String getDecidedBy() { return decidedBy; }
    public Instant getDecidedAt() { return decidedAt; }
    public ReadinessLevel getAiSuggestedLevel() { return aiSuggestedLevel; }
    public Confidence getAiConfidence() { return aiConfidence; }
    public String getAiSnapshot() { return aiSnapshot; }
    public String getTrackerStatusAtDecision() { return trackerStatusAtDecision; }

    public CoordinatorDecision toRecord() {
        return new CoordinatorDecision(id, caseId, decisionType, decidedLevel, reason, decidedBy, decidedAt,
                aiSuggestedLevel, aiConfidence, aiSnapshot, trackerStatusAtDecision);
    }
}
