package al.hackathon.onboarding.today;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** When a PMO user last looked at Today (#99). Schema: {@code V5__today_seen.sql}. */
@Entity
@Table(name = "today_seen")
public class TodaySeen {

    @Id
    @Column(length = 120)
    private String username;
    @Column(name = "seen_at", nullable = false)
    private Instant seenAt;

    protected TodaySeen() {
    }

    public TodaySeen(String username, Instant seenAt) {
        this.username = username;
        this.seenAt = seenAt;
    }

    public String getUsername() { return username; }
    public Instant getSeenAt() { return seenAt; }
}
