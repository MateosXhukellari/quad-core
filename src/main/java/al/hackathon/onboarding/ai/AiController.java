package al.hackathon.onboarding.ai;

import org.springframework.security.access.prepost.PreAuthorize;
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
    private final AiEvaluation evaluation;

    public AiController(AiModeService mode, TraceRecorder traces, AiEvaluation evaluation) {
        this.mode = mode;
        this.traces = traces;
        this.evaluation = evaluation;
    }

    @GetMapping("/status")
    public Map<String, String> status() {
        return Map.of("mode", mode.mode().name(), "provider", mode.provider().id(), "model", mode.model(), "reason", mode.reason(),
                "badge", mode.badge());
    }

    /** Per-agent pass / retry / fallback / rate-limit counts, latency and tokens (#31). */
    @GetMapping("/evaluation")
    @PreAuthorize("hasAnyRole('PMO_COORDINATOR','TECH_LEAD')")
    public AiEvaluation.Summary evaluation() {
        return evaluation.summary();
    }

    @GetMapping(value = "/evaluation.md", produces = "text/markdown")
    @PreAuthorize("hasAnyRole('PMO_COORDINATOR','TECH_LEAD')")
    public String evaluationMarkdown() {
        return evaluation.markdown();
    }

    @GetMapping("/traces/{caseId}")
    @PreAuthorize("hasAnyRole('PMO_COORDINATOR','TECH_LEAD')")
    public List<LlmTrace> traces(@PathVariable String caseId) {
        return traces.tracesFor(caseId);
    }
}
