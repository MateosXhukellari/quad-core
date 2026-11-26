package al.hackathon.onboarding.extraction;

import al.hackathon.onboarding.ai.AiModeService;
import al.hackathon.onboarding.ai.TraceRecorder;
import al.hackathon.onboarding.domain.EmployeeCase;
import al.hackathon.onboarding.domain.EvidenceItem;
import al.hackathon.onboarding.domain.EvidenceType;
import al.hackathon.onboarding.domain.Fact;
import al.hackathon.onboarding.ingestion.TrackerFacts;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;

/**
 * Facade for agent 2. Picks the LLM or fixture implementation from the AI mode, caches results per evidence item,
 * and adds the deterministic tracker-derived facts (the tracker status as a low-authority readiness claim).
 */
@Service
public class EvidenceExtractionAgent {

    private final AiModeService mode;
    private final LlmEvidenceExtractor llm;
    private final FixtureEvidenceExtractor fixtures;
    private final TraceRecorder traces;
    private final Map<String, ExtractionResult> cache = new ConcurrentHashMap<>();

    public EvidenceExtractionAgent(AiModeService mode, LlmEvidenceExtractor llm, FixtureEvidenceExtractor fixtures,
                                   TraceRecorder traces) {
        this.mode = mode;
        this.llm = llm;
        this.fixtures = fixtures;
        this.traces = traces;
    }

    public List<Fact> extract(EmployeeCase employee, List<EvidenceItem> evidence) {
        List<Fact> facts = new ArrayList<>(TrackerFacts.derive(employee));
        for (EvidenceItem item : evidence) {
            if (item.type() == EvidenceType.TRACKER_ROW) {
                continue;
            }
            ExtractionResult result = cache.computeIfAbsent(item.id(), id -> {
                if (mode.online()) {
                    return llm.extract(item);
                }
                traces.offline(employee.caseId(), LlmEvidenceExtractor.AGENT, "Fixture extraction for " + item.id());
                return fixtures.extract(item);
            });
            facts.addAll(result.facts());
        }
        return List.copyOf(facts);
    }

    public void evict(List<EvidenceItem> evidence) {
        evidence.forEach(e -> cache.remove(e.id()));
    }
}
