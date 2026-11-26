package al.hackathon.onboarding.web;

import al.hackathon.onboarding.ingestion.DataQualityReport;
import al.hackathon.onboarding.ingestion.IngestionAgent;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * Issue #32 — makes ingestion problems visible outside the logs:
 * {@code GET /api/data-quality} (JSON) and {@code GET /data-quality} (page).
 */
@Controller
public class DataQualityController {

    private final IngestionAgent ingestion;

    public DataQualityController(IngestionAgent ingestion) {
        this.ingestion = ingestion;
    }

    @GetMapping(path = "/api/data-quality", produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    public DataQualityReport report() {
        return DataQualityReport.of(ingestion);
    }

    @GetMapping("/data-quality")
    public String page(Model model) {
        model.addAttribute("report", DataQualityReport.of(ingestion));
        return "data-quality";
    }
}
