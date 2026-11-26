package al.hackathon.onboarding.live;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import al.hackathon.onboarding.live.LiveEventsTest.RecordingEmitter;
import al.hackathon.onboarding.security.Role;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** #72: a TL validation and a Line Manager note recorded in the app reach the PMO dashboard live. */
// Own in-memory database: this test writes inputs that must not leak into the shared test database.
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:tech-validation-live;DB_CLOSE_DELAY=-1")
@ActiveProfiles("test")
class TechValidationLiveTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    LiveEvents live;

    @Test
    void validationAndNotePublishInputCreatedAndCaseUpdated() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        var pmo = new RecordingEmitter();
        live.subscribe(LiveEventsTest.user(Role.PMO_COORDINATOR, null), pmo);

        mvc.perform(post("/api/cases/ONB-005/technical-validations").with(csrf()).with(login("techlead", Role.TECH_LEAD))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"level\":\"FINAL_READY\",\"note\":\"Handled two complex scenarios alone\"}"))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/cases/ONB-003/notes").with(csrf()).with(login("linemanager", Role.LINE_MANAGER))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"Laptop arrives Friday\"}"))
                .andExpect(status().isCreated());

        assertThat(pmo.named("input.created")).hasSize(2);
        assertThat(pmo.named("input.created").get(0))
                .contains("caseId=ONB-005", "role=TECHNICAL_LEAD", "type=READINESS_VALIDATED", "level=FINAL_READY", "evidenceId=TV-");
        assertThat(pmo.named("input.created").get(1)).contains("caseId=ONB-003", "role=LINE_MANAGER", "type=BLOCKER_NOTE");
        assertThat(pmo.named("case.updated")).hasSize(2);
        assertThat(pmo.named("case.updated").get(0)).contains("caseId=ONB-005", "reason=input", "suggestedLevel=");
    }

    private static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.OidcLoginRequestPostProcessor login(
            String username, Role role) {
        return oidcLogin().idToken(t -> t.claim("preferred_username", username).claim("roles", List.of(role.name())))
                .authorities(new SimpleGrantedAuthority(role.authority()));
    }
}
