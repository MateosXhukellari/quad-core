package al.hackathon.onboarding.web;

import org.springframework.security.test.context.support.WithMockUser;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import al.hackathon.onboarding.review.AuditRepository;
import al.hackathon.onboarding.review.DecisionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@WithMockUser(username = "coordinator", roles = "PMO_COORDINATOR") // #24: these scenarios are the coordinator's
@SpringBootTest
@ActiveProfiles("test")
class DecisionControllerTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    DecisionRepository decisions;

    @Autowired
    AuditRepository audit;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        decisions.deleteAll();
        audit.deleteAll();
    }

    @Test
    void overrideWithoutReasonIs400() throws Exception {
        mvc.perform(post("/api/cases/ONB-002/decisions").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"OVERRIDE\",\"overrideLevel\":\"FINAL_READY\",\"decidedBy\":\"Ana\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Override needs a reason (at least 10 characters)."));
    }

    @Test
    void acceptIsStoredAndBecomesOfficial() throws Exception {
        mvc.perform(post("/api/cases/ONB-002/decisions").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"ACCEPT\",\"decidedBy\":\"Ana\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.decidedLevel").value("PRE_ONBOARDING"))
                .andExpect(jsonPath("$.aiSnapshot").isNotEmpty());
        mvc.perform(get("/api/cases/ONB-002/decisions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.official.decisionType").value("ACCEPT"))
                .andExpect(jsonPath("$.history.length()").value(1));
    }

    @Test
    void noDecisionYetAndUnknownCase() throws Exception {
        mvc.perform(get("/api/cases/ONB-001/decisions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.official").doesNotExist())
                .andExpect(jsonPath("$.history.length()").value(0));
        mvc.perform(get("/api/cases/ONB-999/decisions")).andExpect(status().isNotFound());
        mvc.perform(post("/api/cases/ONB-999/decisions").contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"ACCEPT\"}")).andExpect(status().isNotFound());
    }
}
