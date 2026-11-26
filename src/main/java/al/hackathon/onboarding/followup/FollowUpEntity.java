package al.hackathon.onboarding.followup;

import al.hackathon.onboarding.domain.Severity;
import al.hackathon.onboarding.domain.SourceRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

/** JPA row of a follow-up (#97). Schema: {@code V4__follow_up.sql}. */
@Entity
@Table(name = "follow_up")
public class FollowUpEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "case_id", nullable = false, length = 16)
    private String caseId;
    @Column(name = "action_id", nullable = false, length = 40)
    private String actionId;
    @Column(name = "linked_finding_ids", length = 1000)
    private String linkedFindingIds;
    @Column(nullable = false, length = 1000)
    private String title;
    @Enumerated(EnumType.STRING)
    @Column(name = "owner_role", nullable = false, length = 32)
    private SourceRole ownerRole;
    @Column(name = "owner_name", length = 120)
    private String ownerName;
    @Column(name = "due_date")
    private LocalDate dueDate;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Severity priority;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private FollowUpStatus status;
    @Column(length = 1000)
    private String note;
    @Column(name = "created_by", nullable = false, length = 120)
    private String createdBy;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
    @Column(name = "done_note", length = 1000)
    private String doneNote;
    @Column(name = "done_by", length = 120)
    private String doneBy;
    @Column(name = "done_at")
    private Instant doneAt;
    /** #98: the systems of the linked access findings, fixed when the follow-up is DONE (subjects of its facts). */
    @Column(name = "done_systems", length = 1000)
    private String doneSystems;
    @Column(name = "resolved_finding_ids", length = 1000)
    private String resolvedFindingIds;
    @Column(name = "still_open_finding_ids", length = 1000)
    private String stillOpenFindingIds;

    protected FollowUpEntity() {
    }

    public FollowUpEntity(String caseId, String actionId, List<String> linkedFindingIds, String title, SourceRole ownerRole,
                          String ownerName, LocalDate dueDate, Severity priority, String note, String createdBy, Instant now) {
        this.caseId = caseId;
        this.actionId = actionId;
        this.linkedFindingIds = join(linkedFindingIds);
        this.title = title;
        this.ownerRole = ownerRole;
        this.ownerName = ownerName;
        this.dueDate = dueDate;
        this.priority = priority;
        this.status = FollowUpStatus.OPEN;
        this.note = note;
        this.createdBy = createdBy;
        this.createdAt = now;
        this.updatedAt = now;
    }

    void acknowledge(Instant now) {
        status = FollowUpStatus.ACKNOWLEDGED;
        updatedAt = now;
    }

    void cancel(Instant now) {
        status = FollowUpStatus.CANCELLED;
        updatedAt = now;
    }

    void done(String note, String by, List<String> systems, Instant now) {
        status = FollowUpStatus.DONE;
        doneSystems = join(systems);
        doneNote = note;
        doneBy = by;
        doneAt = now;
        updatedAt = now;
    }

    void outcome(List<String> resolved, List<String> stillOpen) {
        resolvedFindingIds = join(resolved);
        stillOpenFindingIds = join(stillOpen);
    }

    static String join(List<String> ids) {
        return ids == null || ids.isEmpty() ? null : String.join(",", ids);
    }

    static List<String> split(String ids) {
        return ids == null || ids.isBlank() ? List.of() : Arrays.stream(ids.split(",")).map(String::trim).toList();
    }

    public Long getId() { return id; }
    public String getCaseId() { return caseId; }
    public String getActionId() { return actionId; }
    public List<String> getLinkedFindingIds() { return split(linkedFindingIds); }
    public String getTitle() { return title; }
    public SourceRole getOwnerRole() { return ownerRole; }
    public String getOwnerName() { return ownerName; }
    public LocalDate getDueDate() { return dueDate; }
    public Severity getPriority() { return priority; }
    public FollowUpStatus getStatus() { return status; }
    public String getNote() { return note; }
    public String getCreatedBy() { return createdBy; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public String getDoneNote() { return doneNote; }
    public String getDoneBy() { return doneBy; }
    public Instant getDoneAt() { return doneAt; }
    public List<String> getDoneSystems() { return split(doneSystems); }
    public List<String> getResolvedFindingIds() { return split(resolvedFindingIds); }
    public List<String> getStillOpenFindingIds() { return split(stillOpenFindingIds); }
}
