package al.hackathon.onboarding.web;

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

/** Issue #10 — one MockMvc test per endpoint. */
@SpringBootTest
@ActiveProfiles("test")
class ApiControllerTest {

    @Autowired
    WebApplicationContext context;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void listsTenAnalysedCasesHighestRiskFirst() throws Exception {
        mvc.perform(get("/api/cases"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(10))
                .andExpect(jsonPath("$[0].risk").value("HIGH"))
                .andExpect(jsonPath("$[9].caseId").value("ONB-006"))
                .andExpect(jsonPath("$[?(@.caseId=='ONB-002')].suggestedLevel").value("PRE_ONBOARDING"))
                .andExpect(jsonPath("$[?(@.caseId=='ONB-002')].gaps").value(3));
    }

    @Test
    void returnsOneFullAnalysis() throws Exception {
        mvc.perform(get("/api/cases/ONB-005"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.employee.name").value("Eva Stone"))
                .andExpect(jsonPath("$.conflicts[0].resolvedLevel").value("READY_WITH_SUPPORT"))
                .andExpect(jsonPath("$.conflicts[0].winning.evidenceId").value("EV-03"))
                .andExpect(jsonPath("$.readiness.suggestedLevel").value("READY_WITH_SUPPORT"));
    }

    @Test
    void analyzeRerunsThePipeline() throws Exception {
        mvc.perform(post("/api/cases/ONB-002/analyze"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.findings.length()").value(3))
                .andExpect(jsonPath("$.actions[0].priority").value("HIGH"));
    }

    @Test
    void unknownCaseIs404() throws Exception {
        mvc.perform(get("/api/cases/ONB-999")).andExpect(status().isNotFound()).andExpect(jsonPath("$.error").value("Unknown case ONB-999"));
        mvc.perform(post("/api/cases/NOPE/analyze")).andExpect(status().isNotFound());
    }
}
