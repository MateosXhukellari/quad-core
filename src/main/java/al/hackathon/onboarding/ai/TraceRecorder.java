package al.hackathon.onboarding.ai;

import al.hackathon.onboarding.domain.LlmTrace;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Collects AI-call traces per case for the "AI trace" panel and logs them. Prompts/keys are never stored. */
@Component
public class TraceRecorder {

    private static final Logger log = LoggerFactory.getLogger(TraceRecorder.class);
    private final Map<String, List<LlmTrace>> traces = new ConcurrentHashMap<>();

    public void record(String caseId, LlmTrace trace) {
        traces.computeIfAbsent(caseId, k -> new CopyOnWriteArrayList<>()).add(trace);
        log.info("[AI trace] case={} agent={} model={} prompt={} latency={}ms in={} out={} outcome={} {}",
                caseId, trace.agent(), trace.model(), trace.promptVersion(), trace.latencyMs(), trace.inputTokens(),
                trace.outputTokens(), trace.outcome(), trace.detail() == null ? "" : trace.detail());
    }

    public void offline(String caseId, String agent, String detail) {
        record(caseId, new LlmTrace(Instant.now(), agent, "—", "—", 0, null, null, "OFFLINE", detail));
    }

    public void note(String caseId, String agent, String promptVersion, String outcome, String detail) {
        record(caseId, new LlmTrace(Instant.now(), agent, "—", promptVersion, 0, null, null, outcome, detail));
    }

    public List<LlmTrace> tracesFor(String caseId) {
        return new ArrayList<>(traces.getOrDefault(caseId, List.of()));
    }

    /** Every trace of every case, for the evaluation summary (#31). */
    public List<LlmTrace> all() {
        return traces.values().stream().flatMap(List::stream).toList();
    }

    public void clear(String caseId) {
        traces.remove(caseId);
    }
}
