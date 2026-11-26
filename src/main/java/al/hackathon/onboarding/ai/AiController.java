package al.hackathon.onboarding.ai;

import al.hackathon.onboarding.domain.LlmTrace;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Read-only AI endpoints: current mode (for the badge) and the per-case AI trace. Never exposes prompts or keys. */
@RestController
@RequestMapping("/api/ai")
public class AiController {

    private final AiModeService mode;
    private final TraceRecorder traces;

    public AiController(AiModeService mode, TraceRecorder traces) {
        this.mode = mode;
        this.traces = traces;
    }

    @GetMapping("/status")
    public Map<String, String> status() {
        return Map.of("mode", mode.mode().name(), "model", mode.model(), "reason", mode.reason(), "badge", mode.badge());
    }

    @GetMapping("/traces/{caseId}")
    public List<LlmTrace> traces(@PathVariable String caseId) {
        return traces.tracesFor(caseId);
    }
}
