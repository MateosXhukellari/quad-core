package al.hackathon.onboarding.followup;

import al.hackathon.onboarding.security.CurrentUser;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** #97 endpoints; contract in the comment on #97. */
@RestController
public class FollowUpController {

    private final FollowUpService followUps;
    private final CurrentUser current;

    public FollowUpController(FollowUpService followUps, CurrentUser current) {
        this.followUps = followUps;
        this.current = current;
    }

    @PostMapping("/api/cases/{id}/follow-ups")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('PMO_COORDINATOR')")
    public FollowUp create(@PathVariable String id, @RequestBody FollowUpService.NewFollowUp body) {
        return followUps.create(current.require(), id, body);
    }

    @GetMapping("/api/follow-ups")
    public List<FollowUp> list(@RequestParam(required = false) String status, @RequestParam(required = false) String ownerRole,
                               @RequestParam(required = false) String caseId) {
        return followUps.list(current.require(), status, ownerRole, caseId);
    }

    @PatchMapping("/api/follow-ups/{id}")
    public FollowUp update(@PathVariable long id, @RequestBody FollowUpService.Change body) {
        return followUps.update(current.require(), id, body);
    }
}
