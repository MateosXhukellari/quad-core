package al.hackathon.onboarding.inputs;

import al.hackathon.onboarding.security.CurrentUserResolver;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** #60 endpoints (contract posted in #60). */
@RestController
public class InputsController {

    private final RoleInputService inputs;
    private final CurrentUserResolver users;

    public InputsController(RoleInputService inputs, CurrentUserResolver users) {
        this.inputs = inputs;
        this.users = users;
    }

    @PostMapping("/api/cases/{id}/inputs")
    @ResponseStatus(HttpStatus.CREATED)
    public RoleInput create(@PathVariable String id, @RequestBody RoleInputService.NewInput body) {
        return inputs.create(users.current(), id, body);
    }

    @GetMapping("/api/cases/{id}/inputs")
    public List<RoleInput> forCase(@PathVariable String id) {
        return inputs.forCase(users.current(), id);
    }

    /** PMO inbox: {@code open=true} = not yet acknowledged. */
    @GetMapping("/api/inputs")
    public List<RoleInput> inbox(@RequestParam(defaultValue = "false") boolean open) {
        return inputs.inbox(users.current(), open);
    }

    @PostMapping("/api/inputs/{inputId}/ack")
    public RoleInput acknowledge(@PathVariable long inputId) {
        return inputs.acknowledge(users.current(), inputId);
    }
}
