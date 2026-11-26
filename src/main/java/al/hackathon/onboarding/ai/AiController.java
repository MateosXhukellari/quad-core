package al.hackathon.onboarding.ai;

import al.hackathon.onboarding.domain.LlmTrace;
import java.util.List;
import java.util.Map;
import al.hackathon.onboarding.security.CaseAccess;
import al.hackathon.onboarding.security.CurrentUserResolver;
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
    private final CurrentUserResolver users;
    private final CaseAccess access;

    public AiController(AiModeService mode, TraceRecorder traces, AiEvaluation evaluation, CurrentUserResolver users,
                        CaseAccess access) {
        this.mode = mode;
        this.traces = traces;
        this.evaluation = evaluation;
        this.users = users;
        this.access = access;
    }

    @GetMapping("/status")
    public Map<String, String> status() {
        return Map.of("mode", mode.mode().name(), "provider", mode.provider().id(), "model", mode.model(), "reason", mode.reason(),
                "badge", mode.badge());
    }

    /** Per-agent pass / retry / fallback / rate-limit counts, latency and tokens (#31). */
    @GetMapping("/evaluation")
    public AiEvaluation.Summary evaluation() {
        return evaluation.summary();
    }

    @GetMapping(value = "/evaluation.md", produces = "text/markdown")
    public String evaluationMarkdown() {
        return evaluation.markdown();
    }

    @GetMapping("/traces/{caseId}")
    public List<LlmTrace> traces(@PathVariable String caseId) {
        access.denyIfNotVisible(users.current(), caseId); // #59: traces quote the case's evidence
        return traces.tracesFor(caseId);
    }
}
