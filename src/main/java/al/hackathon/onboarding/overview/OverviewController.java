package al.hackathon.onboarding.overview;

import al.hackathon.onboarding.security.CurrentUserResolver;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** #62: {@code GET /api/overview?since=YYYY-MM-DD} for PMO_COORDINATOR and MANAGEMENT. */
@RestController
public class OverviewController {

    private final OverviewService overview;
    private final CurrentUserResolver users;

    public OverviewController(OverviewService overview, CurrentUserResolver users) {
        this.overview = overview;
        this.users = users;
    }

    @GetMapping("/api/overview")
    public Overview overview(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate since) {
        return overview.overview(users.current(), since);
    }
}
