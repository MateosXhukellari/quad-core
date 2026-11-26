package al.hackathon.onboarding.security;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** #24d: profile local-users works without Keycloak, with the same users, roles and case ids as the realm. */
// Own in-memory database, so the decision written here does not leak into other tests.
@SpringBootTest(properties = {"app.auth.demo-password=local-test-password",
        "spring.datasource.url=jdbc:h2:mem:local-users;DB_CLOSE_DELAY=-1"})
@ActiveProfiles({"test", "local-users"})
class LocalUsersFallbackTest {

    static final String PW = "local-test-password";

    @Autowired
    WebApplicationContext context;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void formLoginWithADemoUser() throws Exception {
        // #93: after login everyone lands on their role's dashboard
        mvc.perform(formLogin().user("coordinator").password(PW)).andExpect(authenticated().withRoles("PMO_COORDINATOR"))
                .andExpect(redirectedUrl("/my-dashboard"));
        mvc.perform(formLogin().user("coordinator").password("wrong")).andExpect(unauthenticated());
        // the same public landing page as in Keycloak mode; its Sign in button opens the local form
        mvc.perform(get("/")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/welcome"));
        mvc.perform(get("/sign-in")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/login"));
    }

    @Test
    void sameRolesAndCaseIdsAsTheRealm() throws Exception {
        mvc.perform(get("/api/me").with(httpBasic("leo.marin", PW))).andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("EMPLOYEE"))
                .andExpect(jsonPath("$.caseId").value("ONB-002"))
                .andExpect(jsonPath("$.authMode").value("Local fallback"));
        mvc.perform(get("/api/cases/ONB-005").with(httpBasic("leo.marin", PW))).andExpect(status().isForbidden());
        mvc.perform(get("/api/cases/ONB-005").with(httpBasic("eva.stone", PW))).andExpect(status().isOk());
    }

    @Test
    void basicAuthScriptsNeedNoCsrfTokenAndDecisionsAreSigned() throws Exception {
        mvc.perform(post("/api/cases/ONB-010/decisions").with(httpBasic("coordinator", PW))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"REQUEST_INFO\",\"reason\":\"Need the review date\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.decidedBy").value("coordinator (PMO_COORDINATOR)"));
        mvc.perform(post("/api/cases/ONB-010/decisions").with(httpBasic("techlead", PW))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"ACCEPT\"}"))
                .andExpect(status().isForbidden());
    }
}
