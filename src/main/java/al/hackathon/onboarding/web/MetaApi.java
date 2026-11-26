package al.hackathon.onboarding.web;

import al.hackathon.onboarding.ai.AiModeService;
import al.hackathon.onboarding.config.AppProperties;
import al.hackathon.onboarding.domain.FindingType;
import al.hackathon.onboarding.domain.MovementType;
import al.hackathon.onboarding.domain.ReadinessLevel;
import al.hackathon.onboarding.domain.SourceRole;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Static facts the UI needs once: AI mode (shown as a badge on every page), the "as-of" date, and the display labels
 * of the domain enums, so the Angular app never keeps its own copy of the wording.
 */
@RestController
class MetaApi {

    private final AiModeService ai;
    private final AppProperties props;

    MetaApi(AiModeService ai, AppProperties props) {
        this.ai = ai;
        this.props = props;
    }

    /**
     * @param readinessLevels in rank order (the override drop-down uses this order)
     */
    record Meta(String aiMode, boolean aiOnline, String aiModel, String aiReason, LocalDate referenceDate,
                Map<String, String> readinessLevels, Map<String, String> sourceRoles,
                Map<String, String> findingTypes, Map<String, String> movementTypes) {
    }

    @GetMapping("/api/meta")
    Meta meta() {
        return new Meta(ai.mode().name(), ai.online(), ai.model(), ai.reason(), props.referenceDate(),
                labels(ReadinessLevel.values(), ReadinessLevel::label),
                labels(SourceRole.values(), SourceRole::label),
                labels(FindingType.values(), FindingType::label),
                labels(MovementType.values(), MovementType::label));
    }

    private static <E extends Enum<E>> Map<String, String> labels(E[] values, Function<E, String> label) {
        Map<String, String> m = new LinkedHashMap<>();
        Arrays.stream(values).forEach(v -> m.put(v.name(), label.apply(v)));
        return m;
    }
}
