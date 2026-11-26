package al.hackathon.onboarding.overview;

import al.hackathon.onboarding.security.CurrentUser;
import org.springframework.security.access.prepost.PreAuthorize;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** #62: {@code GET /api/overview?since=YYYY-MM-DD} for PMO_COORDINATOR and MANAGEMENT. */
@RestController
public class OverviewController {

    private final OverviewService overview;
    private final CurrentUser users;

    public OverviewController(OverviewService overview, CurrentUser users) {
        this.overview = overview;
        this.users = users;
    }

    @GetMapping("/api/overview")
    @PreAuthorize("hasAnyRole('PMO_COORDINATOR','MANAGEMENT')")
    public Overview overview(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate since) {
        return overview.overview(users.require(), since);
    }
}
