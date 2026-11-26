package al.hackathon.onboarding.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import al.hackathon.onboarding.config.Json;
import al.hackathon.onboarding.config.OnboardingConfig;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/** Issue #3: the brief's dataset is on the classpath, verbatim, flaws included. */
class DatasetTest {

    record Rows(List<Map<String, String>> cases) {
    }

    private final List<Map<String, String>> rows = Json.readClasspath("data/employees.json", Rows.class).cases();

    private Map<String, String> row(String id) {
        return rows.stream().filter(r -> id.equals(r.get("caseId"))).findFirst().orElseThrow();
    }

    @Test
    void tenTrackerRowsWithFlawsKept() {
        assertThat(rows).hasSize(10);
        assertThat(row("ONB-003").get("project")).isNull();
        assertThat(row("ONB-009").get("project")).isNull();
        assertThat(row("ONB-004").get("manager")).isNull();
    }

    @Test
    void spotCheckLeoEvaIris() {
        assertThat(row("ONB-002")).containsEntry("employee", "Leo Marin").containsEntry("startDate", "2026-10-07")
                .containsEntry("project", "Nimbus").containsEntry("status", "Access Pending").containsEntry("lastUpdate", "2026-10-14");
        assertThat(row("ONB-005")).containsEntry("status", "Ready with Support").containsEntry("manager", "Luca Gray");
        assertThat(row("ONB-007")).containsEntry("status", "On Track").containsEntry("lastUpdate", "2026-09-20");
    }

    @Test
    void eightEvidenceFilesWithBriefWording() throws Exception {
        Resource[] files = new PathMatchingResourcePatternResolver().getResources("classpath:data/evidence/*.md");
        assertThat(files).hasSize(8);
        String leo2 = Arrays.stream(files).filter(f -> f.getFilename().startsWith("EV-02")).findFirst().orElseThrow()
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(leo2).contains("Orion Portal is still awaiting application-owner approval.");
    }

    @Test
    void briefConfigIsEncoded() {
        assertThat(new OnboardingConfig().checklist()).hasSize(11);
    }
}
