package al.hackathon.onboarding.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;

/** The #59 /api/me contract fields the role dashboards (#64, #69-#71) read, kept on top of #24's login. */
class MeContractTest {

    static CurrentUser.AppUser user(String username, Set<Role> roles) {
        return new CurrentUser.AppUser(username, username, roles, null);
    }

    @Test
    void techLeadIsAlsoListedAsTechnicalLead() {
        assertThat(MeController.contractRoles(user("techlead", Set.of(Role.TECH_LEAD))))
                .containsExactly("TECHNICAL_LEAD", "TECH_LEAD");
        assertThat(MeController.contractRoles(user("hr", Set.of(Role.HR)))).containsExactly("HR");
    }

    @Test
    void onlyALineManagerHasAManagerName() {
        assertThat(MeController.managerName(user("linemanager", Set.of(Role.LINE_MANAGER)))).isEqualTo("Sara Neri");
        assertThat(MeController.managerName(user("coordinator", Set.of(Role.PMO_COORDINATOR)))).isNull();
    }
}
