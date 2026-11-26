package al.hackathon.onboarding.pipeline;

import al.hackathon.onboarding.config.AppProperties;
import al.hackathon.onboarding.config.OnboardingConfig;
import al.hackathon.onboarding.conflict.AuthorityConflictResolver;
import al.hackathon.onboarding.conflict.ConflictResolver;
import al.hackathon.onboarding.domain.CaseAnalysis;
import al.hackathon.onboarding.domain.ChecklistResult;
import al.hackathon.onboarding.domain.Conflict;
import al.hackathon.onboarding.domain.EmployeeCase;
import al.hackathon.onboarding.domain.EvidenceItem;
import al.hackathon.onboarding.domain.EvidenceType;
import al.hackathon.onboarding.domain.Fact;
import al.hackathon.onboarding.domain.FactOrigin;
import al.hackathon.onboarding.domain.Finding;
import al.hackathon.onboarding.domain.FindingType;
import al.hackathon.onboarding.domain.NextAction;
import al.hackathon.onboarding.domain.ReadinessAssessment;
import al.hackathon.onboarding.domain.Severity;
import al.hackathon.onboarding.extraction.EvidenceExtractor;
import al.hackathon.onboarding.ingestion.IngestionAgent;
import al.hackathon.onboarding.ingestion.TrackerFacts;
import al.hackathon.onboarding.planning.NextActionPlanner;
import al.hackathon.onboarding.readiness.ReadinessAssessor;
import al.hackathon.onboarding.rules.CaseContext;
import al.hackathon.onboarding.rules.ChecklistEvaluator;
import al.hackathon.onboarding.rules.GapDetector;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Agent 8 — Orchestrator. Runs agents 1→6 for one employee and caches the {@link CaseAnalysis} per case.
 * Agent 7 (human review) is driven by the coordinator, never by the pipeline: nothing here changes a status.
 *
 * <pre>
 * Ingestion → Evidence Extractor → Gap Detector (+ checklist) → Conflict Resolver → Readiness Assessor → Next-Action Planner
 * </pre>
 *
 * <p>{@link #analysis} is cached; {@link #reanalyze} drops the cache entry and runs again. {@link #analyzeAll} runs
 * every case on virtual threads and sorts by risk (HIGH first).
 */
@Service
public class OnboardingPipeline {

    /** shortcut: no LLM path is wired yet (#12–#16), so every analysis is OFFLINE; read it from the AI mode service then. */
    static final String AI_MODE = "OFFLINE";

    private static final Logger log = LoggerFactory.getLogger(OnboardingPipeline.class);

    private final IngestionAgent ingestion;
    private final EvidenceExtractor extractor;
    private final GapDetector gaps;
    private final ChecklistEvaluator checklist;
    private final ConflictResolver resolver;
    private final ReadinessAssessor readiness;
    private final NextActionPlanner planner;
    private final AppProperties props;
    private final OnboardingConfig config;
    private final Map<String, CaseAnalysis> cache = new ConcurrentHashMap<>();

    public OnboardingPipeline(IngestionAgent ingestion, EvidenceExtractor extractor, GapDetector gaps,
                              ChecklistEvaluator checklist, ConflictResolver resolver, ReadinessAssessor readiness,
                              NextActionPlanner planner, AppProperties props, OnboardingConfig config) {
        this.ingestion = ingestion;
        this.extractor = extractor;
        this.gaps = gaps;
        this.checklist = checklist;
        this.resolver = resolver;
        this.readiness = readiness;
        this.planner = planner;
        this.props = props;
        this.config = config;
    }

    /** Cached analysis of one case. @throws NoSuchElementException for an unknown case id */
    public CaseAnalysis analysis(String caseId) {
        employee(caseId);
        return cache.computeIfAbsent(caseId, this::run);
    }

    /** Re-runs the pipeline for one case, replacing the cached result. */
    public CaseAnalysis reanalyze(String caseId) {
        employee(caseId);
        cache.remove(caseId);
        return analysis(caseId);
    }

    public List<CaseAnalysis> analyzeAll() {
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<CaseAnalysis>> futures = ingestion.cases().stream()
                    .map(c -> pool.submit(() -> analysis(c.caseId())))
                    .toList();
            return futures.stream().map(f -> {
                try {
                    return f.get();
                } catch (Exception e) {
                    throw new IllegalStateException("Pipeline failed", e);
                }
            }).sorted(riskOrder()).toList();
        }
    }

    public static Comparator<CaseAnalysis> riskOrder() {
        return Comparator.comparing(CaseAnalysis::risk).reversed()
                .thenComparing(a -> -a.findings().size() - a.conflicts().size())
                .thenComparing(CaseAnalysis::caseId);
    }

    private EmployeeCase employee(String caseId) {
        return ingestion.findCase(caseId).orElseThrow(() -> new NoSuchElementException("Unknown case " + caseId));
    }

    private CaseAnalysis run(String caseId) {
        long start = System.currentTimeMillis();
        EmployeeCase employee = employee(caseId);
        // 1. Ingestion
        List<EvidenceItem> evidence = ingestion.evidenceFor(caseId);
        // 2. Evidence Extractor (+ deterministic tracker facts)
        List<Fact> facts = new ArrayList<>(TrackerFacts.derive(employee));
        evidence.stream().filter(e -> e.type() != EvidenceType.TRACKER_ROW)
                .forEach(e -> facts.addAll(extractor.extract(e).facts()));
        CaseContext ctx = CaseContext.of(employee, evidence, facts, props, config);
        // 3. Gap Detector (+ checklist coverage)
        List<Finding> findings = gaps.detect(ctx);
        List<ChecklistResult> coverage = checklist.evaluate(ctx, findings);
        // 4. Conflict Resolver (rules decide; template explanation until the LLM explainer lands)
        List<Conflict> conflicts = resolver.resolve(ctx).stream()
                .map(c -> c.withExplanation(AuthorityConflictResolver.templateExplanation(ctx, c), FactOrigin.RULE))
                .toList();
        // 5. Readiness Assessor
        ReadinessAssessment assessment = readiness.assess(ctx, findings, conflicts, coverage);
        // 6. Next-Action Planner
        List<NextAction> actions = planner.plan(ctx, findings, conflicts);

        Severity risk = findings.stream().map(Finding::severity)
                .reduce(conflicts.stream().map(Conflict::severity).reduce(Severity.LOW, Severity::max), Severity::max);
        boolean stale = findings.stream().anyMatch(f -> f.type() == FindingType.STALE_STATUS);
        CaseAnalysis a = new CaseAnalysis(employee, evidence, List.copyOf(facts), findings, conflicts, ctx.access(), coverage,
                assessment, actions, risk, stale, List.of(), AI_MODE, Instant.now());
        log.info("Analysed {} in {} ms: risk={} findings={} conflicts={} suggested={}", caseId,
                System.currentTimeMillis() - start, risk, findings.size(), conflicts.size(), assessment.suggestedLevel());
        return a;
    }
}
