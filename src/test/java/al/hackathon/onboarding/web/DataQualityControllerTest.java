package al.hackathon.onboarding.web;

import org.springframework.security.test.context.support.WithMockUser;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import al.hackathon.onboarding.ingestion.DataQualityReport;
import al.hackathon.onboarding.ingestion.FileIngestionAgent;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** Issue #32: ingestion problems are visible via API and page, not only in logs. */
@WithMockUser(username = "coordinator", roles = "PMO_COORDINATOR") // #24: these scenarios are the coordinator's
@SpringBootTest
@ActiveProfiles("test")
class DataQualityControllerTest {

    @Autowired
    WebApplicationContext context;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void realDatasetHasZeroProblems() throws Exception {
        mvc.perform(get("/api/data-quality"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.casesLoaded").value(10))
                .andExpect(jsonPath("$.evidenceLoaded").value(8))
                .andExpect(jsonPath("$.problemCount").value(0))
                .andExpect(jsonPath("$.clean").value(true))
                .andExpect(jsonPath("$.problems").isEmpty());
    }

    @Test
    void pageShowsTheOkBanner() throws Exception {
        mvc.perform(get("/data-quality"))
                .andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString("Input data: OK")))
                .andExpect(content().string(Matchers.containsString("10 tracker rows, 8 evidence items loaded")));
    }

    @Test
    void malformedInputIsListedInTheReport() {
        var report = DataQualityReport.of(new FileIngestionAgent("malformed/employees.json", "classpath:malformed/evidence/*.md"));
        assertThat(report.clean()).isFalse();
        assertThat(report.problemCount()).isGreaterThanOrEqualTo(7);
        assertThat(report.problems()).anyMatch(p -> p.contains("references unknown case NOPE-999"));
        assertThat(report.casesLoaded()).isEqualTo(2);
    }
}
