package al.hackathon.onboarding.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * #24a: keycloak/realm-onboarding.json is code, so it is tested: it holds no secret values (only ${ENV} placeholders),
 * declares the six roles and the case_id attribute, and its users match {@link DemoUsers} (the local fallback).
 */
class RealmFileTest {

    static final Path REALM = Path.of("keycloak", "realm-onboarding.json");

    JsonNode realm() throws Exception {
        return JsonMapper.builder().build().readTree(Files.readString(REALM));
    }

    @Test
    void noSecretValuesOnlyPlaceholders() throws Exception {
        JsonNode r = realm();
        for (JsonNode u : r.get("users")) {
            for (JsonNode c : u.get("credentials")) {
                assertThat(c.get("value").asString()).as(u.get("username").asString()).isEqualTo("${DEMO_PASSWORD}");
                assertThat(c.get("temporary").asBoolean()).isFalse();
            }
        }
        for (JsonNode c : r.get("clients")) {
            if (c.has("secret")) {
                assertThat(c.get("secret").asString()).isEqualTo("${KC_CLIENT_SECRET}");
            }
        }
        Matcher m = Pattern.compile("\\$\\{([A-Z_]+)}").matcher(Files.readString(REALM));
        List<String> placeholders = new ArrayList<>();
        while (m.find()) {
            placeholders.add(m.group(1));
        }
        assertThat(placeholders).containsOnly("DEMO_PASSWORD", "KC_CLIENT_SECRET");
    }

    @Test
    void sixRolesPlusTheTechnicalLeadAliasAndTheClaimAttributes() throws Exception {
        JsonNode r = realm();
        List<String> roles = new ArrayList<>();
        r.get("roles").get("realm").forEach(n -> roles.add(n.get("name").asString()));
        assertThat(roles).containsExactlyInAnyOrder("EMPLOYEE", "HR", "PMO_COORDINATOR", "TECH_LEAD", "TECHNICAL_LEAD",
                "LINE_MANAGER", "MANAGEMENT");
        // #58: TECHNICAL_LEAD (role-dashboard contract) is a composite that includes TECH_LEAD (backend authority)
        for (JsonNode n : r.get("roles").get("realm")) {
            if (n.get("name").asString().equals("TECHNICAL_LEAD")) {
                assertThat(n.get("composites").get("realm").get(0).asString()).isEqualTo("TECH_LEAD");
            }
        }
        String profile = r.get("components").get("org.keycloak.userprofile.UserProfileProvider").get(0)
                .get("config").get("kc.user.profile.config").get(0).asString();
        assertThat(profile).contains("\"name\":\"case_id\"").contains("\"edit\":[\"admin\"]");
    }

    @Test
    void usersMatchTheLocalFallback() throws Exception {
        List<String> fromRealm = new ArrayList<>();
        for (JsonNode u : realm().get("users")) {
            JsonNode attrs = u.get("attributes");
            String caseId = attrs != null && attrs.has("case_id") ? attrs.get("case_id").get(0).asString() : null;
            String role = u.get("realmRoles").get(0).asString();
            fromRealm.add(u.get("username").asString() + "|" + ("TECHNICAL_LEAD".equals(role) ? "TECH_LEAD" : role) + "|" + caseId);
            // #58: every user carries display_name = first + last name (what the dashboards show)
            assertThat(attrs.get("display_name").get(0).asString())
                    .isEqualTo(u.get("firstName").asString() + " " + u.get("lastName").asString());
        }
        List<String> fromCode = DemoUsers.ALL.stream()
                .map(u -> u.username() + "|" + u.role().name() + "|" + u.caseId()).toList();
        assertThat(fromRealm).containsExactlyInAnyOrderElementsOf(fromCode);
    }

    @Test
    void lineManagerStandsForATrackerManagerAndEveryClientCarriesTheClaims() throws Exception {
        JsonNode r = realm();
        String employees = Files.readString(Path.of("src", "main", "resources", "data", "employees.json"));
        for (JsonNode u : r.get("users")) {
            if (u.get("realmRoles").get(0).asString().equals("LINE_MANAGER")) {
                String manager = u.get("attributes").get("manager_name").get(0).asString();
                assertThat(employees).contains("\"manager\": \"" + manager + "\"");
            }
        }
        for (JsonNode c : r.get("clients")) {
            List<String> claims = new ArrayList<>();
            c.get("protocolMappers").forEach(m -> claims.add(m.get("config").get("claim.name").asString()));
            assertThat(claims).as(c.get("clientId").asString())
                    .contains("roles", "case_id", "display_name", "manager_name");
        }
    }

    @Test
    void loginThemeQuadcoreIsSelectedAndShipped() throws Exception {
        assertThat(realm().get("loginTheme").asString()).isEqualTo("quadcore");
        Path theme = Path.of("keycloak", "themes", "quadcore", "login");
        assertThat(Files.readString(theme.resolve("theme.properties"))).contains("parent=keycloak.v2");
        assertThat(theme.resolve("template.ftl")).exists();
        assertThat(theme.resolve("resources/css/quadcore.css")).exists();
        // fonts are self-hosted (the demo may be offline); no Google Fonts link
        assertThat(theme.resolve("resources/fonts/ibm-plex-sans-latin-400-normal.woff2")).exists();
        assertThat(theme.resolve("resources/fonts/bricolage-grotesque-latin-wght-normal.woff2")).exists();
        assertThat(Files.readString(theme.resolve("resources/css/quadcore.css"))).doesNotContain("fonts.googleapis");
        assertThat(Files.readString(theme.resolve("messages/messages_en.properties")))
                .contains("loginAccountTitle=Sign in to Onboarding Readiness Copilot");
    }

    @Test
    void appClientAllowsTheDevServerAndLogoutToTheWelcomePage() throws Exception {
        for (JsonNode c : realm().get("clients")) {
            if (c.get("clientId").asString().equals("onboarding-copilot")) {
                List<String> redirects = new ArrayList<>();
                c.get("redirectUris").forEach(n -> redirects.add(n.asString()));
                assertThat(redirects).contains("http://localhost:8080/login/oauth2/code/keycloak",
                        "http://localhost:4200/login/oauth2/code/keycloak");
                List<String> origins = new ArrayList<>();
                c.get("webOrigins").forEach(n -> origins.add(n.asString()));
                assertThat(origins).contains("http://localhost:8080", "http://localhost:4200");
                assertThat(c.get("attributes").get("post.logout.redirect.uris").asString()).contains("http://localhost:8080/*");
            }
        }
    }

    @Test
    void appClientIsConfidentialStandardFlowAndCiClientIsSeparate() throws Exception {
        for (JsonNode c : realm().get("clients")) {
            String id = c.get("clientId").asString();
            if (id.equals("onboarding-copilot")) {
                assertThat(c.get("publicClient").asBoolean()).isFalse();
                assertThat(c.get("standardFlowEnabled").asBoolean()).isTrue();
                assertThat(c.get("directAccessGrantsEnabled").asBoolean()).isFalse();
                assertThat(c.get("redirectUris").get(0).asString()).isEqualTo("http://localhost:8080/login/oauth2/code/keycloak");
            } else if (id.equals("onboarding-web")) {
                // #58: public Angular client, authorization code + PKCE, dev server redirect
                assertThat(c.get("publicClient").asBoolean()).isTrue();
                assertThat(c.get("standardFlowEnabled").asBoolean()).isTrue();
                assertThat(c.get("directAccessGrantsEnabled").asBoolean()).isFalse();
                assertThat(c.get("attributes").get("pkce.code.challenge.method").asString()).isEqualTo("S256");
                assertThat(c.get("redirectUris").get(0).asString()).isEqualTo("http://localhost:4200/*");
            } else {
                assertThat(id).isEqualTo("onboarding-ci");
                assertThat(c.get("standardFlowEnabled").asBoolean()).isFalse();
            }
        }
    }
}
