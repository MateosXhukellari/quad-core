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
    void sixRolesAndTheCaseIdAttribute() throws Exception {
        JsonNode r = realm();
        List<String> roles = new ArrayList<>();
        r.get("roles").get("realm").forEach(n -> roles.add(n.get("name").asString()));
        assertThat(roles).containsExactlyInAnyOrder("EMPLOYEE", "HR", "PMO_COORDINATOR", "TECH_LEAD", "LINE_MANAGER", "MANAGEMENT");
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
            fromRealm.add(u.get("username").asString() + "|" + u.get("realmRoles").get(0).asString() + "|" + caseId);
        }
        List<String> fromCode = DemoUsers.ALL.stream()
                .map(u -> u.username() + "|" + u.role().name() + "|" + u.caseId()).toList();
        assertThat(fromRealm).containsExactlyInAnyOrderElementsOf(fromCode);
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
            } else {
                assertThat(id).isEqualTo("onboarding-ci");
                assertThat(c.get("standardFlowEnabled").asBoolean()).isFalse();
            }
        }
    }
}
