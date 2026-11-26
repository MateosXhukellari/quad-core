package al.hackathon.onboarding.today;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import al.hackathon.onboarding.followup.FollowUpRepository;
import al.hackathon.onboarding.security.Role;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** Issue #99: the PMO's Today queue, pinned on the 10 offline cases. */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:today;DB_CLOSE_DELAY=-1")
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class TodayTest {

    @Autowired
    WebApplicationContext ctx;
    @Autowired
    FollowUpRepository followUps;
    @Autowired
    al.hackathon.onboarding.review.AuditRepository audit;
    @Autowired
    al.hackathon.onboarding.review.DecisionRepository decisions;
    @Autowired
    al.hackathon.onboarding.input.CaseInputRepository caseInputs;
    @Autowired
    TodaySeenRepository seen;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        // the in-memory DB outlives each test's context: start every test from an empty history
        followUps.deleteAll();
        audit.deleteAll();
        decisions.deleteAll();
        caseInputs.deleteAll();
        seen.deleteAll();
        mvc = MockMvcBuilders.webAppContextSetup(ctx).apply(springSecurity()).build();
    }

    static MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder r, String username, Role role) {
        return r.with(oidcLogin().idToken(t -> t.claim("preferred_username", username).claim("roles", List.of(role.name())))
                .authorities(new SimpleGrantedAuthority(role.authority()))).with(csrf());
    }

    static MockHttpServletRequestBuilder pmo(MockHttpServletRequestBuilder r) {
        return as(r, "coordinator", Role.PMO_COORDINATOR);
    }

    @Test
    void withoutDecisionsOnlyMismatchOrConflictCasesNeedADecision() throws Exception {
        mvc.perform(pmo(get("/api/today"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.asOf").value("2026-10-14"))
                .andExpect(jsonPath("$.lastSeenAt").doesNotExist())
                .andExpect(jsonPath("$.decide[*].caseId", containsInAnyOrder(TodayTest.EXPECTED_DECIDE)))
                .andExpect(jsonPath("$.decide[*].why", everyItem(org.hamcrest.Matchers.is("NO_DECISION_AND_MISMATCH"))))
                .andExpect(jsonPath("$.chase", empty()))
                .andExpect(jsonPath("$.suggestedNudges", hasSize(5)))
                .andExpect(jsonPath("$.suggestedNudges[*].priority", everyItem(org.hamcrest.Matchers.is("HIGH"))));
        String body = mvc.perform(pmo(get("/api/today"))).andReturn().getResponse().getContentAsString();
        List<String> headlines = JsonPath.read(body, "$..headline");
        org.assertj.core.api.Assertions.assertThat(headlines).isNotEmpty().allMatch(h -> h.length() <= 80);
        org.assertj.core.api.Assertions.assertThat(JsonPath.<List<String>>read(body, "$.decide[?(@.caseId == 'ONB-005')].headline"))
                .singleElement().asString().startsWith("Conflicting claims: ").doesNotContain("tracker says");
        mvc.perform(as(get("/api/today"), "management", Role.MANAGEMENT)).andExpect(status().isForbidden());
    }

    static final String[] EXPECTED_DECIDE = {"ONB-005", "ONB-009", "ONB-010"};

    @Test
    void aDecisionClearsTheCaseAndLaterEvidenceBringsItBack() throws Exception {
        mvc.perform(pmo(post("/api/cases/ONB-010/decisions")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"ACCEPT\"}")).andExpect(status().isCreated());
        mvc.perform(pmo(get("/api/today"))).andExpect(jsonPath("$.decide[*].caseId", not(hasItem("ONB-010"))))
                .andExpect(jsonPath("$.changed[0].kind").value("decision"));

        mvc.perform(as(post("/api/cases/ONB-010/technical-validations"), "techlead", Role.TECH_LEAD)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"level\":\"READY_WITH_SUPPORT\",\"note\":\"Observed two production tickets end to end\"}"))
                .andExpect(status().isCreated());
        mvc.perform(pmo(get("/api/today")))
                .andExpect(jsonPath("$.decide[?(@.caseId == 'ONB-010')].why", hasItem("NEW_EVIDENCE")))
                .andExpect(jsonPath("$.decide[?(@.caseId == 'ONB-010')].headline",
                        hasItem("New since your decision: Technical Lead validation by techlead")));
    }

    @Test
    void chaseAndNudgesFollowTheFollowUps() throws Exception {
        mvc.perform(pmo(get("/api/today"))).andExpect(jsonPath("$.suggestedNudges[*].actionId", hasItem("ONB-002-A1")));
        String created = mvc.perform(pmo(post("/api/cases/ONB-002/follow-ups")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"actionId\":\"ONB-002-A1\"}")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        int id = JsonPath.read(created, "$.id");

        mvc.perform(pmo(get("/api/today")))
                .andExpect(jsonPath("$.suggestedNudges[*].actionId", not(hasItem("ONB-002-A1"))))
                .andExpect(jsonPath("$.suggestedNudges", hasSize(lessThanOrEqualTo(5))))
                .andExpect(jsonPath("$.chase", hasSize(1)))
                .andExpect(jsonPath("$.chase[0].followUpId").value(id))
                .andExpect(jsonPath("$.chase[0].ownerRole").value("ACCESS_SUPPORT"))
                .andExpect(jsonPath("$.chase[0].status").value("OPEN"));
        mvc.perform(pmo(patch("/api/follow-ups/" + id)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"ACKNOWLEDGED\"}")).andExpect(status().isOk());
        mvc.perform(pmo(get("/api/today"))).andExpect(jsonPath("$.chase[0].status").value("ACKNOWLEDGED"));
        mvc.perform(pmo(patch("/api/follow-ups/" + id)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"DONE\",\"note\":\"Provisioned and tested 15-Oct\"}")).andExpect(status().isOk());
        mvc.perform(pmo(get("/api/today"))).andExpect(jsonPath("$.chase", empty()))
                .andExpect(jsonPath("$.changed[*].kind", hasItem("follow-up")));
    }

    @Test
    void changedOnlyShowsWhatHappenedSinceTheUserLastLooked() throws Exception {
        mvc.perform(pmo(post("/api/cases/ONB-005/decisions")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"ACCEPT\"}")).andExpect(status().isCreated());
        mvc.perform(pmo(get("/api/today"))).andExpect(jsonPath("$.changed", hasSize(1)));
        mvc.perform(pmo(post("/api/today/seen"))).andExpect(status().isOk()).andExpect(jsonPath("$.lastSeenAt").exists());
        mvc.perform(pmo(get("/api/today"))).andExpect(jsonPath("$.lastSeenAt").exists()).andExpect(jsonPath("$.changed", empty()));
        mvc.perform(pmo(post("/api/cases/ONB-001/decisions")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"ACCEPT\"}")).andExpect(status().isCreated());
        mvc.perform(pmo(get("/api/today"))).andExpect(jsonPath("$.changed", hasSize(1)))
                .andExpect(jsonPath("$.changed[0].caseId").value("ONB-001"));
    }
}
