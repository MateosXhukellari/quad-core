package al.hackathon.onboarding.web;

import al.hackathon.onboarding.ingestion.DataQualityReport;
import al.hackathon.onboarding.ingestion.IngestionAgent;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Puts {@code dataQuality} in every page model so any template (e.g. the dashboard, #17) can show the banner with
 * {@code <div th:replace="~{fragments/data-quality :: banner}"></div>}.
 */
@ControllerAdvice(annotations = org.springframework.stereotype.Controller.class)
public class DataQualityModelAdvice {

    private final IngestionAgent ingestion;

    public DataQualityModelAdvice(IngestionAgent ingestion) {
        this.ingestion = ingestion;
    }

    @ModelAttribute("dataQuality")
    public DataQualityReport dataQuality() {
        return DataQualityReport.of(ingestion);
    }
}
