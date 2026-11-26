package al.hackathon.onboarding.inputs;

import al.hackathon.onboarding.security.CurrentUser;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * #60 endpoints (contract posted in #60). {@code GET /api/cases/{id}/inputs} stays with #24's
 * {@code CaseInputController}; the role inputs of one case are at {@code /api/cases/{id}/role-inputs}.
 */
@RestController
public class InputsController {

    private final RoleInputService inputs;
    private final CurrentUser current;

    public InputsController(RoleInputService inputs, CurrentUser current) {
        this.inputs = inputs;
        this.current = current;
    }

    /** Which type a role may send is checked by the service (400 otherwise). */
    @PostMapping("/api/cases/{id}/inputs")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('EMPLOYEE','LINE_MANAGER','TECH_LEAD','HR')")
    public RoleInput create(@PathVariable String id, @RequestBody RoleInputService.NewInput body) {
        return inputs.create(current.require(), id, body);
    }

    @GetMapping("/api/cases/{id}/role-inputs")
    public List<RoleInput> forCase(@PathVariable String id) {
        return inputs.forCase(current.require(), id);
    }

    /** PMO inbox: {@code open=true} = not yet acknowledged. */
    @GetMapping("/api/inputs")
    @PreAuthorize("hasAnyRole('PMO_COORDINATOR','MANAGEMENT')")
    public List<RoleInput> inbox(@RequestParam(defaultValue = "false") boolean open) {
        return inputs.inbox(current.require(), open);
    }

    @PostMapping("/api/inputs/{inputId}/ack")
    @PreAuthorize("hasRole('PMO_COORDINATOR')")
    public RoleInput acknowledge(@PathVariable long inputId) {
        return inputs.acknowledge(current.require(), inputId);
    }
}
