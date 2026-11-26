package al.hackathon.onboarding.inputs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import al.hackathon.onboarding.domain.AccessRecord;
import al.hackathon.onboarding.domain.CaseAnalysis;
import al.hackathon.onboarding.domain.Fact;
import al.hackathon.onboarding.domain.FactOrigin;
import al.hackathon.onboarding.domain.Finding;
import al.hackathon.onboarding.domain.FindingType;
import al.hackathon.onboarding.domain.ReadinessLevel;
import al.hackathon.onboarding.pipeline.OnboardingPipeline;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** Issue #60: stakeholder inputs become cited evidence, re-analyse the case and reach the PMO inbox. */
@SpringBootTest
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class RoleInputsTest {

    @Autowired
    WebApplicationContext ctx;
    @Autowired
    OnboardingPipeline pipeline;
    @Autowired
    RoleInputRepository repository;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
        mvc = MockMvcBuilders.webAppContextSetup(ctx).build();
    }

    static MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder r, String role, String name) {
        return r.header("X-Dev-Roles", role).header("X-Dev-Name", name);
    }

    /** Sends as a user who may see the case: an employee of that case, or the line manager named {@code name}. */
    private void send(String caseId, String role, String name, String json) throws Exception {
        mvc.perform(as(post("/api/cases/" + caseId + "/inputs"), role, name)
                        .header("X-Dev-Case-Id", caseId).header("X-Dev-Manager-Name", name)
                        .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isCreated());
    }

    @Test
    void technicalLeadValidationLiftsTheCapAndResolvesEvasConflict() throws Exception {
        CaseAnalysis before = pipeline.analysis("ONB-005");
        assertThat(before.readiness().suggestedLevel()).isEqualTo(ReadinessLevel.READY_WITH_SUPPORT);
        assertThat(before.readiness().rulesApplied()).noneMatch(r -> r.contains("Technical Lead validated"));

        mvc.perform(as(post("/api/cases/ONB-005/inputs"), "TECHNICAL_LEAD", "Tara Lead").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"READINESS_VALIDATED\",\"payload\":{\"level\":\"FINAL_READY\"},\"note\":\"Observed both complex scenarios\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("TECHNICAL_LEAD"))
                .andExpect(jsonPath("$.authorName").value("Tara Lead"))
                .andExpect(jsonPath("$.evidenceId").value(org.hamcrest.Matchers.startsWith("EV-IN-")))
                .andExpect(jsonPath("$.payload.level").value("FINAL_READY"));

        CaseAnalysis after = pipeline.analysis("ONB-005");
        Fact validation = after.facts().stream().filter(f -> f.origin() == FactOrigin.HUMAN_INPUT).findFirst().orElseThrow();
        assertThat(validation.value()).isEqualTo("FINAL_READY");
        assertThat(after.evidence(validation.evidenceId()).body()).contains(validation.quote());
        // The R6 cap ("no technical-owner validation") no longer applies: FINAL_READY is now suggested
        assertThat(after.readiness().suggestedLevel()).isEqualTo(ReadinessLevel.FINAL_READY);
        assertThat(after.readiness().rulesApplied()).noneMatch(r -> r.startsWith("R6"));
        // ...and the Technical Lead vs Line Manager conflict is settled by the newest technical-owner claim
        assertThat(after.conflicts()).allSatisfy(c -> assertThat(c.resolvedLevel()).isEqualTo(ReadinessLevel.FINAL_READY));
    }

    @Test
    void anEmployeeConfirmationIsASelfReportAndDoesNotCompleteAnUnapprovedAccount() throws Exception {
        send("ONB-002", "EMPLOYEE", "Leo Marin", "{\"type\":\"ACCESS_CONFIRMED\",\"payload\":{\"system\":\"Orion Portal\"}}");
        send("ONB-002", "EMPLOYEE", "Leo Marin", "{\"type\":\"ACCESS_CONFIRMED\",\"payload\":{\"system\":\"Nova VPN\"}}");
        CaseAnalysis leo = pipeline.analysis("ONB-002");

        AccessRecord orion = record(leo, "Orion Portal");
        assertThat(orion.isComplete()).as("Access Support still says awaiting approval").isFalse();
        assertThat(leo.findings()).extracting(Finding::title).anyMatch(t -> t.startsWith("Orion Portal"));
        // Nova VPN was already active per Access Support; Leo's confirmation is the missing "it works"
        assertThat(record(leo, "Nova VPN").isComplete()).isTrue();
        assertThat(leo.facts()).filteredOn(f -> f.origin() == FactOrigin.HUMAN_INPUT)
                .allSatisfy(f -> assertThat(f.sourceRole()).isEqualTo(al.hackathon.onboarding.domain.SourceRole.EMPLOYEE));
    }

    @Test
    void inputsAppearInTheAuditTrailAndThePmoInbox() throws Exception {
        send("ONB-002", "EMPLOYEE", "Leo Marin", "{\"type\":\"QUESTION\",\"payload\":{\"text\":\"Who approves Orion Portal?\"}}");
        mvc.perform(get("/api/cases/ONB-002/audit"))
                .andExpect(jsonPath("$[*].eventType", hasItem("INPUT_QUESTION")))
                .andExpect(jsonPath("$[*].eventType", hasItem("REANALYZED")));
        mvc.perform(get("/api/inputs?open=true")).andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].type").value("QUESTION"));
        long id = repository.findAll().getFirst().getId();

        // Only the PMO acknowledges
        mvc.perform(as(post("/api/inputs/" + id + "/ack"), "TECHNICAL_LEAD", "Tara Lead")).andExpect(status().isForbidden());
        mvc.perform(post("/api/inputs/" + id + "/ack")).andExpect(status().isOk())
                .andExpect(jsonPath("$.acknowledgedBy").value("Coordinator (dev)"));
        mvc.perform(get("/api/inputs?open=true")).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/inputs")).andExpect(jsonPath("$", hasSize(1)));
        mvc.perform(get("/api/cases/ONB-002/inputs")).andExpect(jsonPath("$[0].evidenceId").value("EV-IN-" + id));
    }

    @Test
    void theServerChecksRoleTypeAndPayload() throws Exception {
        String validation = "{\"type\":\"READINESS_VALIDATED\",\"payload\":{\"level\":\"FINAL_READY\"}}";
        // wrong role for the type → 400
        mvc.perform(as(post("/api/cases/ONB-002/inputs"), "EMPLOYEE", "Leo Marin").header("X-Dev-Case-Id", "ONB-002")
                        .contentType(MediaType.APPLICATION_JSON).content(validation))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("invalid_input"));
        // bad payload → 400
        mvc.perform(as(post("/api/cases/ONB-005/inputs"), "TECHNICAL_LEAD", "Tara Lead").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"READINESS_VALIDATED\",\"payload\":{\"level\":\"VERY_READY\"}}"))
                .andExpect(status().isBadRequest());
        mvc.perform(as(post("/api/cases/ONB-005/inputs"), "TECHNICAL_LEAD", "Tara Lead").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"NOT_A_TYPE\",\"payload\":{}}"))
                .andExpect(status().isBadRequest());
        // case not visible → 403
        mvc.perform(as(post("/api/cases/ONB-005/inputs"), "EMPLOYEE", "Leo Marin").header("X-Dev-Case-Id", "ONB-002")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"QUESTION\",\"payload\":{\"text\":\"hi\"}}"))
                .andExpect(status().isForbidden());
        assertThat(repository.count()).isZero();
    }

    @Test
    void theTrackerIsNeverChanged() throws Exception {
        send("ONB-008", "HR", "Hana HR", "{\"type\":\"START_CONFIRMED\",\"payload\":{\"startDate\":\"2026-10-03\",\"movement\":\"New Hire\"}}");
        send("ONB-008", "LINE_MANAGER", "Mark Hale", "{\"type\":\"BLOCKER_RESOLVED\",\"payload\":{\"findingId\":\"ONB-008-UNVERIFIED_STATUS\"}}");
        CaseAnalysis theo = pipeline.analysis("ONB-008");
        assertThat(theo.employee().trackerStatus()).isEqualTo("Blocked");
        // The line manager's statement is now evidence about the blocker, so "Blocked with no reason" no longer fires
        assertThat(theo.findings()).extracting(Finding::type).doesNotContain(FindingType.UNVERIFIED_STATUS);
    }

    private static AccessRecord record(CaseAnalysis a, String system) {
        return a.access().stream().filter(r -> r.system().equalsIgnoreCase(system)).findFirst().orElseThrow();
    }
}
