package al.hackathon.onboarding.live;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import al.hackathon.onboarding.security.CurrentUser;
import al.hackathon.onboarding.security.Role;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.OidcLoginRequestPostProcessor;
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

    static CurrentUser.AppUser user(Role role, String caseId) {
        return new CurrentUser.AppUser("u", role.label(), Set.of(role), caseId);
    }

    @Test
    void publishedEventsReachOnlySubscribersThatMaySeeTheCase() {
        var live = new LiveEvents(3600);
        var pmo = new RecordingEmitter();
        var leo = new RecordingEmitter();
        var eva = new RecordingEmitter();
        live.subscribe(user(Role.PMO_COORDINATOR, null), pmo);
        live.subscribe(user(Role.EMPLOYEE, "ONB-002"), leo);
        live.subscribe(user(Role.EMPLOYEE, "ONB-005"), eva);
        assertThat(live.subscriberCount()).isEqualTo(3);
        assertThat(pmo.named("hello")).hasSize(1);

        live.publish(LiveEvents.CASE_UPDATED, "ONB-002", Map.of("risk", "HIGH", "suggestedLevel", "PRE_ONBOARDING", "reason", "input"));
        live.publish(LiveEvents.CASE_UPDATED, "ONB-005", Map.of("risk", "MEDIUM", "suggestedLevel", "FINAL_READY", "reason", "input"));

        assertThat(pmo.named("case.updated")).hasSize(2);
        // An employee subscriber never gets another case's event
        assertThat(leo.named("case.updated")).hasSize(1).allMatch(e -> e.contains("caseId=ONB-002"));
        assertThat(eva.named("case.updated")).hasSize(1).allMatch(e -> e.contains("caseId=ONB-005"));
        assertThat(pmo.named("case.updated").getFirst()).contains("suggestedLevel=PRE_ONBOARDING", "at=", "id:");
        live.shutdown();
    }

    @Test
    void aDeadTabWhoseEmitterCannotBeClosedNeverFailsThePublisher() {
        var live = new LiveEvents(3600);
        var dead = new SseEmitter() {
            boolean helloSent;

            @Override
            public void send(SseEventBuilder builder) throws IOException {
                if (helloSent) {
                    throw new IllegalStateException("AsyncContext already completed");
                }
                helloSent = true;
            }

            @Override
            public void completeWithError(Throwable ex) {
                throw new IllegalStateException("A non-container thread attempted to use the AsyncContext after an error");
            }
        };
        var pmo = new RecordingEmitter();
        live.subscribe(user(Role.PMO_COORDINATOR, null), dead);
        live.subscribe(user(Role.PMO_COORDINATOR, null), pmo);

        live.publish(LiveEvents.CASE_UPDATED, "ONB-004", Map.of("risk", "HIGH", "suggestedLevel", "SHADOWING", "reason", "input"));

        assertThat(live.subscriberCount()).isEqualTo(1);
        assertThat(pmo.named("case.updated")).hasSize(1);
        live.shutdown();
    }

    @Test
    void heartbeatAndDeadClientsAreHandled() {
        var live = new LiveEvents(3600);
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
        live.subscribe(user(Role.PMO_COORDINATOR, null), ok);
        live.subscribe(user(Role.PMO_COORDINATOR, null), dead);
        live.ping();
        assertThat(ok.sent.getLast()).contains(":ping");
        assertThat(live.subscriberCount()).isEqualTo(1);
        live.shutdown();
    }

    @org.junit.jupiter.api.Nested
    @SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:live-events;DB_CLOSE_DELAY=-1")
    @ActiveProfiles("test")
    @DirtiesContext
    class OverHttp {

        @Autowired
        WebApplicationContext ctx;

        @Test
        void aDecisionInOneWindowShowsUpInAnotherWithinOneSecond() throws Exception {
            MockMvc mvc = MockMvcBuilders.webAppContextSetup(ctx).apply(springSecurity()).build();
            MvcResult pmoWindow = mvc.perform(get("/api/events").with(login("coordinator", Role.PMO_COORDINATOR, null))
                            .accept(MediaType.TEXT_EVENT_STREAM))
                    .andExpect(request().asyncStarted()).andReturn();
            MvcResult leoWindow = mvc.perform(get("/api/events").with(login("leo.marin", Role.EMPLOYEE, "ONB-002"))
                            .accept(MediaType.TEXT_EVENT_STREAM))
                    .andExpect(request().asyncStarted()).andReturn();

            long start = System.nanoTime();
            mvc.perform(post("/api/cases/ONB-010/decisions").with(login("coordinator", Role.PMO_COORDINATOR, null)).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"ACCEPT\"}")).andExpect(status().isCreated());

            String pmo = waitFor(pmoWindow, "event:decision.recorded", start);
            assertThat(pmo).contains("event:hello", "\"caseId\":\"ONB-010\"", "\"decidedBy\":\"coordinator (PMO_COORDINATOR)\"",
                    "event:case.updated");
            // Leo (ONB-002) must not learn about Owen's (ONB-010) decision
            assertThat(leoWindow.getResponse().getContentAsString()).contains("event:hello").doesNotContain("ONB-010");
        }

        static OidcLoginRequestPostProcessor login(String username, Role role, String caseId) {
            return oidcLogin().idToken(t -> {
                t.claim("preferred_username", username).claim("roles", List.of(role.name()));
                if (caseId != null) {
                    t.claim("case_id", caseId);
                }
            }).authorities(new SimpleGrantedAuthority(role.authority()));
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
