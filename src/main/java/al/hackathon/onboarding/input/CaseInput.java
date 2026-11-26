package al.hackathon.onboarding.input;

import al.hackathon.onboarding.domain.ReadinessLevel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** Something a logged-in person added to a case (table {@code case_input}, Flyway V2). Append-only. */
@Entity
@Table(name = "case_input")
public class CaseInput {

    public enum Kind {
        /** Technical Lead's technical validation of readiness. */
        TECH_VALIDATION,
        /** Line Manager's note on a practical blocker. */
        BLOCKER_NOTE
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "case_id", nullable = false, length = 16)
    private String caseId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Kind kind;

    @Enumerated(EnumType.STRING)
    @Column(length = 32)
    private ReadinessLevel level;

    @Column(nullable = false, length = 2000)
    private String text;

    @Column(nullable = false, length = 120)
    private String author;

    @Column(name = "author_role", nullable = false, length = 32)
    private String authorRole;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected CaseInput() {
    }

    public CaseInput(String caseId, Kind kind, ReadinessLevel level, String text, String author, String authorRole,
                     Instant createdAt) {
        this.caseId = caseId;
        this.kind = kind;
        this.level = level;
        this.text = text;
        this.author = author;
        this.authorRole = authorRole;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public String getCaseId() {
        return caseId;
    }

    public Kind getKind() {
        return kind;
    }

    public ReadinessLevel getLevel() {
        return level;
    }

    public String getText() {
        return text;
    }

    public String getAuthor() {
        return author;
    }

    public String getAuthorRole() {
        return authorRole;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
