package al.hackathon.onboarding.live;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import al.hackathon.onboarding.TestFixtures;
import al.hackathon.onboarding.security.CaseAccess;
import al.hackathon.onboarding.security.CurrentUser;
import al.hackathon.onboarding.security.Role;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Issue #61: live events reach subscribed dashboards, filtered by the #59 visibility rule. */
class LiveEventsTest {

    /** Captures what would be written to the stream. */
    static class RecordingEmitter extends SseEmitter {
        final List<String> sent = new ArrayList<>();

        @Override
        public void send(SseEventBuilder builder) throws IOException {
            sent.add(builder.build().stream().map(d -> String.valueOf(d.getData())).collect(Collectors.joining()));
        }

        List<String> named(String event) {
            return sent.stream().filter(s -> s.contains("event:" + event + "\n")).toList();
        }
    }

    static CurrentUser user(Role role, String caseId, String managerName) {
        return new CurrentUser(role.name(), "u", Set.of(role), caseId, managerName);
    }

    @Test
    void publishedEventsReachOnlySubscribersThatMaySeeTheCase() {
        var live = new LiveEvents(new CaseAccess(TestFixtures.INGESTION), 3600);
        var pmo = new RecordingEmitter();
        var leo = new RecordingEmitter();
        var sara = new RecordingEmitter();
        live.subscribe(user(Role.PMO_COORDINATOR, null, null), pmo);
        live.subscribe(user(Role.EMPLOYEE, "ONB-002", null), leo);
        live.subscribe(user(Role.LINE_MANAGER, null, "Sara Neri"), sara);
        assertThat(live.subscriberCount()).isEqualTo(3);
        assertThat(pmo.named("hello")).hasSize(1);

        live.publish(LiveEvents.CASE_UPDATED, "ONB-002", Map.of("risk", "HIGH", "suggestedLevel", "PRE_ONBOARDING", "reason", "input"));
        live.publish(LiveEvents.CASE_UPDATED, "ONB-005", Map.of("risk", "MEDIUM", "suggestedLevel", "FINAL_READY", "reason", "input"));

        assertThat(pmo.named("case.updated")).hasSize(2);
        // An employee subscriber never gets another case's event
        assertThat(leo.named("case.updated")).hasSize(1).allMatch(e -> e.contains("caseId=ONB-002"));
        assertThat(sara.named("case.updated")).hasSize(1).allMatch(e -> e.contains("caseId=ONB-002"));
        assertThat(pmo.named("case.updated").getFirst()).contains("suggestedLevel=PRE_ONBOARDING", "at=", "id:");
        live.shutdown();
    }

    @Test
    void heartbeatAndDeadClientsAreHandled() {
        var live = new LiveEvents(new CaseAccess(TestFixtures.INGESTION), 3600);
        var ok = new RecordingEmitter();
        var dead = new RecordingEmitter() {
            @Override
            public void send(SseEventBuilder builder) throws IOException {
                if (!sent.isEmpty()) {
                    throw new IOException("Broken pipe");
                }
                super.send(builder);
            }
        };
        live.subscribe(user(Role.PMO_COORDINATOR, null, null), ok);
        live.subscribe(user(Role.PMO_COORDINATOR, null, null), dead);
        live.ping();
        assertThat(ok.sent.getLast()).contains(":ping");
        assertThat(live.subscriberCount()).isEqualTo(1);
        live.shutdown();
    }

    @org.junit.jupiter.api.Nested
    @SpringBootTest
    @ActiveProfiles("test")
    @DirtiesContext
    class OverHttp {

        @Autowired
        WebApplicationContext ctx;

        @Test
        void aDecisionInOneWindowShowsUpInAnotherWithinOneSecond() throws Exception {
            MockMvc mvc = MockMvcBuilders.webAppContextSetup(ctx).build();
            MvcResult pmoWindow = mvc.perform(get("/api/events").accept(MediaType.TEXT_EVENT_STREAM))
                    .andExpect(request().asyncStarted()).andReturn();
            MvcResult leoWindow = mvc.perform(get("/api/events").accept(MediaType.TEXT_EVENT_STREAM)
                            .header("X-Dev-Roles", "EMPLOYEE").header("X-Dev-Case-Id", "ONB-002"))
                    .andExpect(request().asyncStarted()).andReturn();

            long start = System.nanoTime();
            mvc.perform(post("/api/cases/ONB-010/decisions").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"type\":\"ACCEPT\",\"decidedBy\":\"Coordinator\"}")).andExpect(status().isCreated());

            String pmo = waitFor(pmoWindow, "event:decision.recorded", start);
            assertThat(pmo).contains("event:hello", "\"caseId\":\"ONB-010\"", "\"decidedBy\":\"Coordinator\"", "event:case.updated");
            // Leo (ONB-002) must not learn about Owen's (ONB-010) decision
            assertThat(leoWindow.getResponse().getContentAsString()).contains("event:hello").doesNotContain("ONB-010");
        }

        private static String waitFor(MvcResult r, String marker, long startNanos) throws Exception {
            while (System.nanoTime() - startNanos < 1_000_000_000L) {
                String body = r.getResponse().getContentAsString();
                if (body.contains(marker)) {
                    return body;
                }
                Thread.sleep(10);
            }
            throw new AssertionError("No " + marker + " within 1s: " + r.getResponse().getContentAsString());
        }
    }
}
