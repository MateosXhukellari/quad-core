package al.hackathon.onboarding.web;

import al.hackathon.onboarding.security.CurrentUser;
import al.hackathon.onboarding.security.CurrentUserResolver;
import al.hackathon.onboarding.security.Role;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** #59: who am I, as the server sees it. The role dashboards route on {@code roles}. */
@RestController
public class MeController {

    public record Me(String name, String username, List<String> roles, String caseId, String managerName, String securityMode) {
    }

    private final CurrentUserResolver users;

    public MeController(CurrentUserResolver users) {
        this.users = users;
    }

    @GetMapping("/api/me")
    public Me me() {
        CurrentUser u = users.current();
        return new Me(u.name(), u.username(), u.roles().stream().map(Role::name).sorted().toList(),
                u.has(Role.EMPLOYEE) ? u.caseId() : null, u.has(Role.LINE_MANAGER) ? u.managerName() : null,
                users.mode().id());
    }
}
