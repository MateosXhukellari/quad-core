package al.hackathon.onboarding.today;

import al.hackathon.onboarding.security.CurrentUser;
import java.time.Instant;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** #99 endpoints (PMO only); contract in the comment on #99. */
@RestController
@PreAuthorize("hasRole('PMO_COORDINATOR')")
public class TodayController {

    private final TodayService today;
    private final CurrentUser current;

    public TodayController(TodayService today, CurrentUser current) {
        this.today = today;
        this.current = current;
    }

    @GetMapping("/api/today")
    public Today today() {
        return today.today(current.require());
    }

    @PostMapping("/api/today/seen")
    public Map<String, Instant> seen() {
        return Map.of("lastSeenAt", today.markSeen(current.require()));
    }
}
