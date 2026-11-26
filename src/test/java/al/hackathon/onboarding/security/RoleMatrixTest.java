package al.hackathon.onboarding.security;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.OidcLoginRequestPostProcessor;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * #24c: every row of the role → permission matrix (docs/spec/identity-access.md), through the real filter chain with
 * Keycloak-shaped OIDC logins (claims {@code preferred_username}, {@code roles}, {@code case_id}).
 * Writes only to ONB-003, ONB-007 and ONB-009 (other tests share the H2 database).
 */
// Own in-memory database: this test records a TL validation and a blocker note, which must not leak into the
// shared test database that GoldenCasesTest and the other pipeline tests read (order-dependent failures in CI).
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:role-matrix;DB_CLOSE_DELAY=-1")
@ActiveProfiles("test")
class RoleMatrixTest {

    @Autowired
    WebApplicationContext context;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    static OidcLoginRequestPostProcessor login(String username, Role role, String caseId) {
        return oidcLogin()
                .idToken(t -> {
                    t.claim("preferred_username", username).claim("roles", List.of(role.name()));
                    if (caseId != null) {
                        t.claim("case_id", caseId);
                    }
                })
                .authorities(new SimpleGrantedAuthority(role.authority()));
    }

    static final OidcLoginRequestPostProcessor COORDINATOR = login("coordinator", Role.PMO_COORDINATOR, null);
    static final OidcLoginRequestPostProcessor TECH_LEAD = login("techlead", Role.TECH_LEAD, null);
    static final OidcLoginRequestPostProcessor LINE_MANAGER = login("linemanager", Role.LINE_MANAGER, null);
    static final OidcLoginRequestPostProcessor HR = login("hr", Role.HR, null);
    static final OidcLoginRequestPostProcessor MANAGEMENT = login("management", Role.MANAGEMENT, null);
    static final OidcLoginRequestPostProcessor LEO = login("leo.marin", Role.EMPLOYEE, "ONB-002");

    static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder b, String body) {
        return b.with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    static final String ACCEPT = "{\"type\":\"ACCEPT\",\"decidedBy\":\"Someone Else\"}";
    static final String NOTE = "{\"text\":\"Laptop still not delivered, cannot run the Nova VPN client\"}";
    static final String VALIDATION = "{\"level\":\"READY_WITH_SUPPORT\",\"note\":\"Observed two standard requests handled alone\"}";

    @Nested
    class NotLoggedIn {
        @Test
        void apiIs401PagesGoToTheWelcomePageHealthIsPublic() throws Exception {
            mvc.perform(get("/api/cases")).andExpect(status().isUnauthorized());
            mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
            mvc.perform(get("/api/cases/ONB-002")).andExpect(status().isUnauthorized());
            // #93: pages without a session go to the public landing page (it has the Sign in button)
            mvc.perform(get("/")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/welcome"));
            mvc.perform(get("/cases/ONB-002")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/welcome"));
            mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        }

        @Test
        void welcomeSignInAndMetaArePublicButHoldNoCaseData() throws Exception {
            mvc.perform(get("/welcome")).andExpect(status().isOk()).andExpect(forwardedUrl("/index.html"));
            mvc.perform(get("/sign-in")).andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/oauth2/authorization/keycloak"));
            mvc.perform(get("/api/meta")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.aiMode").exists());
        }

        @Test
        void loggedInVisitorsSkipTheWelcomePage() throws Exception {
            mvc.perform(get("/welcome").with(COORDINATOR)).andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/my-dashboard"));
        }

        @Test
        void csrfIsOnForLoggedInPosts() throws Exception {
            mvc.perform(post("/api/cases/ONB-007/decisions").with(COORDINATOR).contentType(MediaType.APPLICATION_JSON)
                    .content(ACCEPT)).andExpect(status().isForbidden());
        }
    }

    @Nested
    class PmoCoordinator {
        @Test
        void seesAllCasesAndTheActionsBoardAndMakesTheFinalDecision() throws Exception {
            mvc.perform(get("/api/cases").with(COORDINATOR)).andExpect(jsonPath("$", hasSize(10)));
            mvc.perform(get("/api/actions").with(COORDINATOR)).andExpect(status().isOk());
            mvc.perform(get("/api/audit").with(COORDINATOR)).andExpect(status().isOk());
            mvc.perform(json(post("/api/cases/ONB-007/decisions"), ACCEPT).with(COORDINATOR))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.decidedBy").value("coordinator (PMO_COORDINATOR)"));
            mvc.perform(post("/api/cases/ONB-007/analyze").with(COORDINATOR).with(csrf())).andExpect(status().isOk());
        }

        @Test
        void cannotRecordTechnicalValidationOrNotes() throws Exception {
            mvc.perform(json(post("/api/cases/ONB-009/technical-validations"), VALIDATION).with(COORDINATOR))
                    .andExpect(status().isForbidden());
            mvc.perform(json(post("/api/cases/ONB-009/notes"), NOTE).with(COORDINATOR)).andExpect(status().isForbidden());
        }
    }

    @Nested
    class TechLead {
        @Test
        void cannotMakeTheFinalDecision() throws Exception {
            mvc.perform(json(post("/api/cases/ONB-005/decisions"), ACCEPT).with(TECH_LEAD)).andExpect(status().isForbidden());
            mvc.perform(post("/api/cases/ONB-005/analyze").with(TECH_LEAD).with(csrf())).andExpect(status().isForbidden());
        }

        @Test
        void technicalValidationBecomesTheHighestAuthorityEvidence() throws Exception {
            mvc.perform(get("/api/cases").with(TECH_LEAD)).andExpect(jsonPath("$", hasSize(10)));
            mvc.perform(json(post("/api/cases/ONB-009/technical-validations"), VALIDATION).with(TECH_LEAD))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.evidence[?(@.fromRole == 'TECHNICAL_LEAD')].title", hasItem("Technical validation (in app)")))
                    .andExpect(jsonPath("$.facts[?(@.origin == 'HUMAN')].sourceRole", contains("TECHNICAL_LEAD")))
                    .andExpect(jsonPath("$.facts[?(@.origin == 'HUMAN')].value", contains("READY_WITH_SUPPORT")));
            mvc.perform(get("/api/cases/ONB-009/inputs").with(COORDINATOR))
                    .andExpect(jsonPath("$[0].kind").value("TECH_VALIDATION"))
                    .andExpect(jsonPath("$[0].author").value("techlead"));
            mvc.perform(get("/api/cases/ONB-009/audit").with(COORDINATOR))
                    .andExpect(jsonPath("$[*].actor", hasItem("techlead (TECH_LEAD)")));
        }
    }

    @Nested
    class LineManager {
        @Test
        void readsEveryCaseAndAddsBlockerNotesOnly() throws Exception {
            mvc.perform(get("/api/cases").with(LINE_MANAGER)).andExpect(jsonPath("$", hasSize(10)));
            mvc.perform(get("/api/cases/ONB-005").with(LINE_MANAGER)).andExpect(status().isOk());
            mvc.perform(json(post("/api/cases/ONB-003/notes"), NOTE).with(LINE_MANAGER))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.evidence[?(@.fromRole == 'LINE_MANAGER')].body",
                            hasItem(containsString("Laptop still not delivered"))));
            mvc.perform(json(post("/api/cases/ONB-003/decisions"), ACCEPT).with(LINE_MANAGER)).andExpect(status().isForbidden());
            mvc.perform(json(post("/api/cases/ONB-003/technical-validations"), VALIDATION).with(LINE_MANAGER))
                    .andExpect(status().isForbidden());
            mvc.perform(get("/api/actions").with(LINE_MANAGER)).andExpect(status().isForbidden());
        }
    }

    @Nested
    class Hr {
        @Test
        void seesHeaderMovementAndChecklistItemsOneToThreeOnly() throws Exception {
            mvc.perform(get("/api/cases").with(HR)).andExpect(jsonPath("$", hasSize(10)));
            mvc.perform(get("/api/cases/ONB-002").with(HR)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.employee.name").value("Leo Marin"))
                    .andExpect(jsonPath("$.employee.movement").value("REALLOCATION"))
                    .andExpect(jsonPath("$.checklist", hasSize(lessThanOrEqualTo(3))))
                    .andExpect(jsonPath("$.evidence", empty()))
                    .andExpect(jsonPath("$.facts", empty()))
                    .andExpect(jsonPath("$.actions", empty()));
            mvc.perform(get("/api/cases/ONB-002/evidence/EV-02").with(HR)).andExpect(status().isForbidden());
            mvc.perform(get("/api/cases/ONB-002/decisions").with(HR)).andExpect(status().isForbidden());
            mvc.perform(get("/api/audit").with(HR)).andExpect(status().isForbidden());
            mvc.perform(get("/api/data-quality").with(HR)).andExpect(status().isOk());
        }
    }

    @Nested
    class Management {
        @Test
        void dashboardAndRiskOverviewReadOnly() throws Exception {
            mvc.perform(get("/api/cases").with(MANAGEMENT)).andExpect(jsonPath("$", hasSize(10)));
            mvc.perform(get("/api/actions").with(MANAGEMENT)).andExpect(status().isOk());
            mvc.perform(get("/api/audit").with(MANAGEMENT)).andExpect(status().isOk());
            mvc.perform(json(post("/api/cases/ONB-002/decisions"), ACCEPT).with(MANAGEMENT)).andExpect(status().isForbidden());
            mvc.perform(json(post("/api/cases/ONB-002/notes"), NOTE).with(MANAGEMENT)).andExpect(status().isForbidden());
            mvc.perform(post("/api/cases/ONB-002/analyze").with(MANAGEMENT).with(csrf())).andExpect(status().isForbidden());
        }
    }

    @Nested
    class Employee {
        @Test
        void leoSeesOnlyHisOwnCase() throws Exception {
            mvc.perform(get("/api/cases").with(LEO)).andExpect(jsonPath("$[*].caseId", contains("ONB-002")));
            mvc.perform(get("/api/cases/ONB-002").with(LEO)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.actions", not(empty())));
            mvc.perform(get("/api/cases/ONB-002/evidence/EV-02").with(LEO)).andExpect(status().isOk());
            mvc.perform(get("/api/cases/ONB-005").with(LEO)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.detail").value("You can only see your own onboarding case."));
            mvc.perform(get("/api/cases/ONB-005/evidence/EV-03").with(LEO)).andExpect(status().isForbidden());
            mvc.perform(get("/api/cases/ONB-005/decisions").with(LEO)).andExpect(status().isForbidden());
            mvc.perform(get("/api/cases/ONB-005/inputs").with(LEO)).andExpect(status().isForbidden());
        }

        @Test
        void leoCannotChangeAnything() throws Exception {
            mvc.perform(json(post("/api/cases/ONB-002/decisions"), ACCEPT).with(LEO)).andExpect(status().isForbidden());
            mvc.perform(get("/api/actions").with(LEO)).andExpect(status().isForbidden());
            mvc.perform(get("/api/audit").with(LEO)).andExpect(status().isForbidden());
        }

        @Test
        void meCarriesRoleCaseAndAuthMode() throws Exception {
            mvc.perform(get("/api/me").with(LEO)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.username").value("leo.marin"))
                    .andExpect(jsonPath("$.displayName").value("Leo Marin"))
                    .andExpect(jsonPath("$.role").value("EMPLOYEE"))
                    .andExpect(jsonPath("$.caseId").value("ONB-002"))
                    .andExpect(jsonPath("$.authMode").value("Keycloak"))
                    .andExpect(jsonPath("$.permissions", contains("cases:read:own")));
        }
    }
}
