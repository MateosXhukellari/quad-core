package al.hackathon.onboarding.web;

import org.springframework.security.test.context.support.WithMockUser;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@WithMockUser(username = "coordinator", roles = "PMO_COORDINATOR") // #24: these scenarios are the coordinator's
@SpringBootTest
@ActiveProfiles("test")
class CaseControllerTest {

    @Autowired
    WebApplicationContext context;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void listsTenAnalysedCases() throws Exception {
        mvc.perform(get("/api/cases"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(10))
                .andExpect(jsonPath("$[0].risk").value("HIGH"))
                .andExpect(jsonPath("$[*].caseId", hasItem("ONB-005")))
                .andExpect(jsonPath("$[?(@.caseId == 'ONB-005')].suggestedLevelLabel").value("Ready with Support"))
                .andExpect(jsonPath("$[?(@.caseId == 'ONB-009')].suggestedLevel").value("CANNOT_ASSESS"));
    }

    @Test
    void returnsOneFullAnalysis() throws Exception {
        mvc.perform(get("/api/cases/ONB-002"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.employee.caseId").value("ONB-002"))
                .andExpect(jsonPath("$.readiness.suggestedLevel").value("PRE_ONBOARDING"))
                .andExpect(jsonPath("$.actions[*].action", hasItem(org.hamcrest.Matchers.startsWith(
                        "Chase Access Support for Leo's Orion Portal"))))
                .andExpect(jsonPath("$.findings[0].evidenceIds").isNotEmpty());
    }

    @Test
    void reanalyzesOneCase() throws Exception {
        mvc.perform(post("/api/cases/ONB-005/analyze"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conflicts[0].resolvedLevel").value("READY_WITH_SUPPORT"))
                .andExpect(jsonPath("$.aiMode").value("OFFLINE"));
    }

    @Test
    void unknownCaseIs404() throws Exception {
        mvc.perform(get("/api/cases/ONB-999")).andExpect(status().isNotFound());
        mvc.perform(post("/api/cases/ONB-999/analyze")).andExpect(status().isNotFound());
    }
}
