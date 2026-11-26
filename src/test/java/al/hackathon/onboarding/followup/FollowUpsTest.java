package al.hackathon.onboarding.followup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import al.hackathon.onboarding.domain.CaseAnalysis;
import al.hackathon.onboarding.domain.Finding;
import al.hackathon.onboarding.domain.Severity;
import al.hackathon.onboarding.domain.SourceRole;
import al.hackathon.onboarding.live.LiveEvents;
import al.hackathon.onboarding.pipeline.OnboardingPipeline;
import al.hackathon.onboarding.security.CurrentUser;
import al.hackathon.onboarding.security.Role;
import com.jayway.jsonpath.JsonPath;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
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
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Issues #97 (follow-ups) and #98 (a completed follow-up becomes evidence and re-analyses the case). */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:follow-ups;DB_CLOSE_DELAY=-1")
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class FollowUpsTest {

    @Autowired
    WebApplicationContext ctx;
    @Autowired
    FollowUpRepository repository;
    @Autowired
    OnboardingPipeline pipeline;
    @Autowired
    LiveEvents live;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
        mvc = MockMvcBuilders.webAppContextSetup(ctx).apply(springSecurity()).build();
    }

    /** Captures what would be written to an SSE stream. */
    static class Recorder extends SseEmitter {
        final List<String> sent = new ArrayList<>();

        @Override
        public synchronized void send(SseEventBuilder builder) throws IOException {
            sent.add(builder.build().stream().map(d -> String.valueOf(d.getData())).collect(Collectors.joining()));
        }

        synchronized List<String> named(String event) {
            return sent.stream().filter(s -> s.contains("event:" + event + "\n")).toList();
        }
    }

    static MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder r, String username, Role role, String caseId) {
        return r.with(oidcLogin().idToken(t -> {
            t.claim("preferred_username", username).claim("roles", List.of(role.name()));
            if (caseId != null) {
                t.claim("case_id", caseId);
            }
        }).authorities(new SimpleGrantedAuthority(role.authority()))).with(csrf());
    }

    static MockHttpServletRequestBuilder pmo(MockHttpServletRequestBuilder r) {
        return as(r, "coordinator", Role.PMO_COORDINATOR, null);
    }

    private long nudge(String caseId, String actionId) throws Exception {
        String body = mvc.perform(pmo(post("/api/cases/" + caseId + "/follow-ups")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"actionId\":\"" + actionId + "\",\"note\":\"Please answer by Thursday\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private MockHttpServletRequestBuilder change(long id, String status, String note) {
        return patch("/api/follow-ups/" + id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"" + status + "\"" + (note == null ? "" : ",\"note\":\"" + note + "\"") + "}");
    }

    @Test
    void theLineManagerCompletesTheosNudgeAndThePmoSeesItLive() throws Exception {
        var pmoWindow = new Recorder();
        live.subscribe(new CurrentUser.AppUser("coordinator", "PMO", Set.of(Role.PMO_COORDINATOR), null), pmoWindow);
        var hrWindow = new Recorder();
        live.subscribe(new CurrentUser.AppUser("hr", "HR", Set.of(Role.HR), null), hrWindow);

        long id = nudge("ONB-008", "ONB-008-A1");
        assertThat(pmoWindow.named("follow-up.created")).hasSize(1);
        assertThat(hrWindow.named("follow-up.created")).as("not HR's follow-up").isEmpty();

        // the line manager sees it in their list, HR does not
        mvc.perform(as(get("/api/follow-ups"), "linemanager", Role.LINE_MANAGER, null))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].ownerRole").value("LINE_MANAGER"))
                .andExpect(jsonPath("$[0].ownerName").value("Mark Hale"))
                .andExpect(jsonPath("$[0].closableBy").value("OWNER"))
                .andExpect(jsonPath("$[0].linkedFindingIds", contains("ONB-008-UNVERIFIED_STATUS")))
                .andExpect(jsonPath("$[0].waitingDays").value(0))
                .andExpect(jsonPath("$[0].overdue").value(false));
        mvc.perform(as(get("/api/follow-ups"), "hr", Role.HR, null)).andExpect(jsonPath("$", empty()));
        // HR can't complete a Line Manager follow-up; DONE without a note is refused
        mvc.perform(as(change(id, "DONE", "done"), "hr", Role.HR, null)).andExpect(status().isForbidden());
        mvc.perform(as(change(id, "DONE", null), "linemanager", Role.LINE_MANAGER, null)).andExpect(status().isBadRequest());

        mvc.perform(as(change(id, "ACKNOWLEDGED", null), "linemanager", Role.LINE_MANAGER, null))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACKNOWLEDGED"));
        long start = System.nanoTime();
        mvc.perform(as(change(id, "DONE", "Waiting for the client VPN token; Mark owns it, due 16-Oct"), "linemanager",
                        Role.LINE_MANAGER, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.evidenceId").value("FU-" + id))
                .andExpect(jsonPath("$.doneBy").value("linemanager (LINE_MANAGER)"))
                // #98: the blocker now has a reason, so "Blocked with no reason" is gone
                .andExpect(jsonPath("$.resolvedFindingIds", contains("ONB-008-UNVERIFIED_STATUS")))
                .andExpect(jsonPath("$.stillOpenFindingIds", empty()));
        assertThat(System.nanoTime() - start).isLessThan(1_000_000_000L);
        assertThat(pmoWindow.named("follow-up.updated")).hasSize(2).last().asString().contains("status=DONE");
        assertThat(pmoWindow.named("case.updated")).last().asString().contains("reason=follow-up");

        // finished: no second completion; the audit log has every step
        mvc.perform(as(change(id, "DONE", "again"), "linemanager", Role.LINE_MANAGER, null)).andExpect(status().isConflict());
        mvc.perform(pmo(get("/api/cases/ONB-008/audit")))
                .andExpect(jsonPath("$[*].eventType", hasItem("FOLLOW_UP_CREATED")))
                .andExpect(jsonPath("$[*].eventType", hasItem("FOLLOW_UP_ACKNOWLEDGED")))
                .andExpect(jsonPath("$[*].eventType", hasItem("FOLLOW_UP_DONE")));
        // the note is on the case's evidence trail
        mvc.perform(pmo(get("/api/cases/ONB-008")))
                .andExpect(jsonPath("$.evidence[?(@.id == 'FU-" + id + "')].title", contains("Follow-up done (in app)")));
    }

    @Test
    void aDuplicateOpenFollowUpIsRefusedAndOnlyThePmoNudges() throws Exception {
        nudge("ONB-008", "ONB-008-A1");
        mvc.perform(pmo(post("/api/cases/ONB-008/follow-ups")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"actionId\":\"ONB-008-A1\"}")).andExpect(status().isConflict());
        mvc.perform(pmo(post("/api/cases/ONB-008/follow-ups")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"actionId\":\"ONB-008-A9\"}")).andExpect(status().isNotFound());
        mvc.perform(as(post("/api/cases/ONB-008/follow-ups"), "linemanager", Role.LINE_MANAGER, null)
                .contentType(MediaType.APPLICATION_JSON).content("{\"actionId\":\"ONB-008-A2\"}")).andExpect(status().isForbidden());
    }

    @Test
    void thePmoClosesLeosOrionApprovalOnBehalfOfAccessSupport() throws Exception {
        CaseAnalysis before = pipeline.analysis("ONB-002");
        assertThat(before.findings()).extracting(Finding::id).contains("ONB-002-ACCESS_INCOMPLETE-ORION_PORTAL");
        var pmoWindow = new Recorder();
        live.subscribe(new CurrentUser.AppUser("coordinator", "PMO", Set.of(Role.PMO_COORDINATOR), null), pmoWindow);

        long id = nudge("ONB-002", "ONB-002-A2");
        mvc.perform(pmo(get("/api/follow-ups?ownerRole=ACCESS_SUPPORT")))
                .andExpect(jsonPath("$[0].closableBy").value("PMO_ON_BEHALF"));
        // Leo (the employee) may not close Access Support's task
        mvc.perform(as(change(id, "DONE", "works"), "leo.marin", Role.EMPLOYEE, "ONB-002")).andExpect(status().isForbidden());
        mvc.perform(pmo(change(id, "DONE", "Approved and tested 15-Oct"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.resolvedFindingIds", contains("ONB-002-ACCESS_INCOMPLETE-ORION_PORTAL")));

        CaseAnalysis after = pipeline.analysis("ONB-002");
        assertThat(after.findings()).extracting(Finding::id).doesNotContain("ONB-002-ACCESS_INCOMPLETE-ORION_PORTAL");
        assertThat(after.findings().size()).isLessThan(before.findings().size());
        assertThat(after.evidence("FU-" + id).body()).contains("on behalf of Access Support", "Approved and tested 15-Oct");
        assertThat(pmoWindow.named("case.updated")).hasSize(1).first().asString().contains("reason=follow-up");
    }

    @Test
    void anEmployeeClosingAnAccessFollowUpAloneDoesNotResolveIt() throws Exception {
        // An employee-owned follow-up on the still-unapproved Orion Portal (not produced by today's planner: seeded)
        FollowUpEntity f = repository.save(new FollowUpEntity("ONB-002", "ONB-002-A2", List.of("ONB-002-ACCESS_INCOMPLETE-ORION_PORTAL"),
                "Confirm Orion Portal works for you", SourceRole.EMPLOYEE, "Leo Marin", null, Severity.HIGH, null,
                "coordinator (PMO_COORDINATOR)", Instant.now()));
        mvc.perform(as(get("/api/follow-ups"), "leo.marin", Role.EMPLOYEE, "ONB-002")).andExpect(jsonPath("$", hasSize(1)));
        mvc.perform(as(get("/api/follow-ups"), "eva.stone", Role.EMPLOYEE, "ONB-005")).andExpect(jsonPath("$", empty()));
        mvc.perform(as(change(f.getId(), "DONE", "It works for me now"), "leo.marin", Role.EMPLOYEE, "ONB-002"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resolvedFindingIds", empty()))
                .andExpect(jsonPath("$.stillOpenFindingIds", contains("ONB-002-ACCESS_INCOMPLETE-ORION_PORTAL")));
    }
}
