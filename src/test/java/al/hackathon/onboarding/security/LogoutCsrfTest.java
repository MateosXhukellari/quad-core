package al.hackathon.onboarding.security;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import al.hackathon.onboarding.config.Json;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** #95: the sidebar's Log out is a form POST; it must pass CSRF with the token from /api/csrf (and only with that). */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:logout-csrf;DB_CLOSE_DELAY=-1")
@ActiveProfiles("test")
class LogoutCsrfTest {

    @Autowired
    WebApplicationContext context;

    MockMvc mvc;
    MockHttpSession session;
    Cookie xsrfCookie;
    String maskedToken;

    @BeforeEach
    void loginAndFetchToken() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        session = new MockHttpSession();
        MvcResult r = mvc.perform(get("/api/csrf").session(session).with(RoleMatrixTest.COORDINATOR))
                .andExpect(status().isOk()).andReturn();
        xsrfCookie = r.getResponse().getCookie("XSRF-TOKEN");
        maskedToken = Json.MAPPER.readTree(r.getResponse().getContentAsString()).get("token").asString();
    }

    @Test
    void logoutFormWithTheMaskedTokenRedirects() throws Exception {
        mvc.perform(post("/logout").session(session).cookie(xsrfCookie).param("_csrf", maskedToken)
                        .with(RoleMatrixTest.COORDINATOR))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    void logoutFormWithTheRawCookieOrAWrongTokenIsStillRejected() throws Exception {
        // the old bug: the raw cookie value as a form parameter
        mvc.perform(post("/logout").session(session).cookie(xsrfCookie).param("_csrf", xsrfCookie.getValue())
                        .with(RoleMatrixTest.COORDINATOR))
                .andExpect(status().isForbidden());
        mvc.perform(post("/logout").session(session).cookie(xsrfCookie).param("_csrf", "not-a-token")
                        .with(RoleMatrixTest.COORDINATOR))
                .andExpect(status().isForbidden());
    }

    @Test
    void csrfEndpointNeedsALogin() throws Exception {
        mvc.perform(get("/api/csrf")).andExpect(status().isUnauthorized());
    }
}
