package al.hackathon.onboarding.overview;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** Issue #62: the PMO meeting / Management overview, pinned on the 10 offline cases. */
@SpringBootTest
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class OverviewTest {

    @Autowired
    WebApplicationContext ctx;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(ctx).build();
    }

    @Test
    void aggregatesTheTenOfflineCases() throws Exception {
        mvc.perform(get("/api/overview"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.asOf").value("2026-10-14"))
                .andExpect(jsonPath("$.since").value("2026-10-07"))
                .andExpect(jsonPath("$.totalCases").value(10))
                .andExpect(jsonPath("$.byRisk.HIGH").value(7))
                .andExpect(jsonPath("$.byRisk.MEDIUM").value(2))
                .andExpect(jsonPath("$.byRisk.LOW").value(1))
                .andExpect(jsonPath("$.byLevel.PRE_ONBOARDING").value(2))
                .andExpect(jsonPath("$.byLevel.SHADOWING").value(3))
                .andExpect(jsonPath("$.byLevel.PARTIALLY_READY").value(1))
                .andExpect(jsonPath("$.byLevel.READY_WITH_SUPPORT").value(1))
                .andExpect(jsonPath("$.byLevel.CANNOT_ASSESS").value(3))
                .andExpect(jsonPath("$.byLevel.FINAL_READY").value(0))
                .andExpect(jsonPath("$.byMovement['New Hire']").value(6))
                .andExpect(jsonPath("$.byMovement.Reallocation").value(4))
                .andExpect(jsonPath("$.byProject", hasSize(9)))
                .andExpect(jsonPath("$.byProject[0].cases").value(2))
                .andExpect(jsonPath("$.stale", contains("ONB-003", "ONB-007")))
                .andExpect(jsonPath("$.blocked", contains("ONB-002", "ONB-007", "ONB-008")))
                .andExpect(jsonPath("$.missingReadinessDate", contains("ONB-010")))
                .andExpect(jsonPath("$.awaitingDecision", hasSize(10)))
                .andExpect(jsonPath("$.checklistCompletion.overall").value(0.17))
                .andExpect(jsonPath("$.checklistCompletion.byCase['ONB-005']").value(0.45))
                .andExpect(jsonPath("$.blockersByOwnerRole[0].ownerRole").value("TECHNICAL_LEAD"))
                .andExpect(jsonPath("$.blockersByOwnerRole[0].open").value(9))
                .andExpect(jsonPath("$.blockersByOwnerRole[0].top", hasSize(3)))
                .andExpect(jsonPath("$.upcomingActions", hasSize(20)))
                .andExpect(jsonPath("$.upcomingActions[0].dueDate").value("2026-10-15"))
                .andExpect(jsonPath("$.deltas.newBlockers").value(6))
                .andExpect(jsonPath("$.deltas.decisionsMade").value(0))
                .andExpect(jsonPath("$.deltas.inputsReceived").value(0));
    }

    @Test
    void decisionsAndInputsShowUpInDeltasAndActivity() throws Exception {
        mvc.perform(post("/api/cases/ONB-010/decisions").contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"ACCEPT\",\"decidedBy\":\"Coordinator\"}")).andExpect(status().isCreated());
        mvc.perform(post("/api/cases/ONB-008/inputs").header("X-Dev-Roles", "LINE_MANAGER").header("X-Dev-Name", "Mark Hale")
                        .header("X-Dev-Manager-Name", "Mark Hale").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"BLOCKER_RESOLVED\",\"payload\":{\"findingId\":\"ONB-008-UNVERIFIED_STATUS\"}}"))
                .andExpect(status().isCreated());

        // `since` is a real date for decisions and inputs: use today so the fresh rows count
        String today = LocalDate.now(java.time.ZoneOffset.UTC).toString();
        mvc.perform(get("/api/overview").param("since", today))
                .andExpect(jsonPath("$.deltas.decisionsMade").value(1))
                .andExpect(jsonPath("$.deltas.inputsReceived").value(1))
                .andExpect(jsonPath("$.deltas.resolvedBlockers").value(1))
                .andExpect(jsonPath("$.awaitingDecision", hasSize(9)))
                .andExpect(jsonPath("$.activity[*].kind", hasItem("decision")))
                .andExpect(jsonPath("$.activity[*].kind", hasItem("input")))
                .andExpect(jsonPath("$.activity[0].caseId").value("ONB-008"));
    }

    @Test
    void onlyPmoAndManagementMayReadIt() throws Exception {
        mvc.perform(get("/api/overview").header("X-Dev-Roles", "MANAGEMENT")).andExpect(status().isOk());
        for (String role : new String[] {"EMPLOYEE", "LINE_MANAGER", "TECHNICAL_LEAD", "HR"}) {
            mvc.perform(get("/api/overview").header("X-Dev-Roles", role).header("X-Dev-Case-Id", "ONB-002")
                    .header("X-Dev-Manager-Name", "Sara Neri")).andExpect(status().isForbidden());
        }
    }
}
