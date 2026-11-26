package al.hackathon.onboarding.security;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** Issue #59: the server decides what each role may see; mocked Keycloak JWTs, CI stays offline. */
class RoleAccessTest {

    static JwtRequestPostProcessor employee(String name, String caseId) {
        return jwt().jwt(j -> j.subject(name).claim("roles", List.of("EMPLOYEE")).claim("display_name", name).claim("case_id", caseId));
    }

    static JwtRequestPostProcessor lineManager(String name) {
        return jwt().jwt(j -> j.subject(name).claim("roles", List.of("LINE_MANAGER")).claim("display_name", name).claim("manager_name", name));
    }

    static JwtRequestPostProcessor role(String role, String name) {
        return jwt().jwt(j -> j.subject(name).claim("roles", List.of(role)).claim("display_name", name));
    }

    @Nested
    @SpringBootTest(properties = "app.security.mode=keycloak")
    @ActiveProfiles("test")
    @DirtiesContext
    class KeycloakMode {

        @Autowired
        WebApplicationContext ctx;
        MockMvc mvc;

        @BeforeEach
        void setUp() {
            mvc = MockMvcBuilders.webAppContextSetup(ctx).apply(springSecurity()).build();
        }

        @Test
        void noTokenIs401WithJson() throws Exception {
            mvc.perform(get("/api/cases")).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error").value("unauthenticated"));
        }

        @Test
        void healthStaysPublic() throws Exception {
            mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        }

        @Test
        void meComesFromTheTokenClaims() throws Exception {
            mvc.perform(get("/api/me").with(lineManager("Sara Neri")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.name").value("Sara Neri"))
                    .andExpect(jsonPath("$.roles", contains("LINE_MANAGER")))
                    .andExpect(jsonPath("$.managerName").value("Sara Neri"))
                    .andExpect(jsonPath("$.caseId").doesNotExist())
                    .andExpect(jsonPath("$.securityMode").value("keycloak"));
        }

        @Test
        void realmAccessRolesAreAFallback() throws Exception {
            mvc.perform(get("/api/me").with(jwt().jwt(j -> j.subject("t").claim("realm_access", java.util.Map.of("roles", List.of("technical_lead", "offline_access"))))))
                    .andExpect(jsonPath("$.roles", contains("TECHNICAL_LEAD")));
        }

        @Test
        void employeeSeesOnlyTheirOwnCase() throws Exception {
            var leo = employee("Leo Marin", "ONB-002");
            mvc.perform(get("/api/cases").with(leo))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].caseId").value("ONB-002"));
            mvc.perform(get("/api/cases/ONB-002").with(leo)).andExpect(status().isOk());
            // Acceptance: an employee token for ONB-002 gets 403 on ONB-005
            mvc.perform(get("/api/cases/ONB-005").with(leo))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error").value("forbidden"));
            mvc.perform(get("/api/cases/ONB-005/evidence/EV-03").with(leo)).andExpect(status().isForbidden());
            mvc.perform(get("/api/cases/ONB-005/decisions").with(leo)).andExpect(status().isForbidden());
            mvc.perform(get("/api/cases/ONB-005/audit").with(leo)).andExpect(status().isForbidden());
            mvc.perform(get("/api/ai/traces/ONB-005").with(leo)).andExpect(status().isForbidden());
        }

        @Test
        void lineManagerSeesOnlyTheirTeam() throws Exception {
            // Acceptance: Sara Neri's line-manager token sees only her team (Leo, ONB-002)
            mvc.perform(get("/api/cases").with(lineManager("Sara Neri")))
                    .andExpect(jsonPath("$[*].caseId", contains("ONB-002")));
            mvc.perform(get("/api/cases/ONB-005").with(lineManager("Sara Neri"))).andExpect(status().isForbidden());
            mvc.perform(get("/api/actions").with(lineManager("Sara Neri")))
                    .andExpect(jsonPath("$[*].actions[*].action.caseId", org.hamcrest.Matchers.everyItem(org.hamcrest.Matchers.is("ONB-002"))));
        }

        @Test
        void otherRolesSeeEveryCase() throws Exception {
            for (String r : List.of("PMO_COORDINATOR", "TECHNICAL_LEAD", "HR", "MANAGEMENT")) {
                mvc.perform(get("/api/cases").with(role(r, "Someone"))).andExpect(jsonPath("$", hasSize(10)));
            }
        }

        @Test
        void unknownCaseIs404() throws Exception {
            mvc.perform(get("/api/cases/ONB-999").with(role("PMO_COORDINATOR", "Pat PMO")))
                    .andExpect(status().isNotFound()).andExpect(jsonPath("$.error").value("not_found"));
        }

        @Test
        void onlyThePmoDecidesAndDecidedByComesFromTheToken() throws Exception {
            String body = "{\"type\":\"ACCEPT\",\"decidedBy\":\"Somebody Else\"}";
            mvc.perform(post("/api/cases/ONB-010/decisions").with(role("TECHNICAL_LEAD", "Tara Lead"))
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isForbidden());
            mvc.perform(post("/api/cases/ONB-010/decisions").with(role("PMO_COORDINATOR", "Pat PMO"))
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.decidedBy").value("Pat PMO"));
        }

        @Test
        void devHeadersAreIgnoredInKeycloakMode() throws Exception {
            mvc.perform(get("/api/cases").with(employee("Leo Marin", "ONB-002")).header("X-Dev-Roles", "PMO_COORDINATOR"))
                    .andExpect(jsonPath("$", hasSize(1)));
        }
    }

    @Nested
    @SpringBootTest
    @ActiveProfiles("test")
    class OffMode {

        @Autowired
        WebApplicationContext ctx;
        MockMvc mvc;

        @BeforeEach
        void setUp() {
            mvc = MockMvcBuilders.webAppContextSetup(ctx).apply(springSecurity()).build();
        }

        @Test
        void noHeadersMeansTheDevCoordinator() throws Exception {
            mvc.perform(get("/api/me"))
                    .andExpect(jsonPath("$.roles", contains("PMO_COORDINATOR")))
                    .andExpect(jsonPath("$.name").value(CurrentUserResolver.DEV_NAME))
                    .andExpect(jsonPath("$.securityMode").value("off"));
            mvc.perform(get("/api/cases")).andExpect(jsonPath("$", hasSize(10)));
        }

        @Test
        void devHeadersImpersonateARole() throws Exception {
            mvc.perform(get("/api/cases").header("X-Dev-Roles", "EMPLOYEE").header("X-Dev-Case-Id", "ONB-005"))
                    .andExpect(jsonPath("$[*].caseId", contains("ONB-005")));
            mvc.perform(get("/api/cases").header("X-Dev-Roles", "LINE_MANAGER,EMPLOYEE")
                            .header("X-Dev-Manager-Name", "Sara Neri").header("X-Dev-Case-Id", "ONB-005"))
                    .andExpect(jsonPath("$[*].caseId", containsInAnyOrder("ONB-002", "ONB-005")));
        }
    }
}
