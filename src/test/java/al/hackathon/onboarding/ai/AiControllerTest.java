package al.hackathon.onboarding.ai;

import org.springframework.security.test.context.support.WithMockUser;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** #12 / #16: with no key the app runs OFFLINE, reports it for the badge, and serves the per-case AI trace. */
@WithMockUser(username = "coordinator", roles = "PMO_COORDINATOR") // #24: these scenarios are the coordinator's
@SpringBootTest
@ActiveProfiles("test")
class AiControllerTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    TraceRecorder traces;

    @Test
    void statusIsOfflineWithoutKey() throws Exception {
        MockMvcBuilders.webAppContextSetup(context).build()
                .perform(get("/api/ai/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("OFFLINE"))
                .andExpect(jsonPath("$.provider").value("anthropic"))
                .andExpect(jsonPath("$.badge").value("AI: OFFLINE (fixtures)"));
    }

    @Test
    void tracesAreServedPerCase() throws Exception {
        traces.offline("ONB-TEST", "EvidenceExtractor", "Fixture extraction for EV-02");
        MockMvcBuilders.webAppContextSetup(context).build()
                .perform(get("/api/ai/traces/ONB-TEST"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].agent").value("EvidenceExtractor"))
                .andExpect(jsonPath("$[0].outcome").value("OFFLINE"));
    }
}
