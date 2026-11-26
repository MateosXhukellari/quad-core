package al.hackathon.onboarding.pipeline;

import al.hackathon.onboarding.ai.AiModeService;
import al.hackathon.onboarding.ai.TraceRecorder;
import al.hackathon.onboarding.config.AppProperties;
import al.hackathon.onboarding.config.OnboardingConfig;
import al.hackathon.onboarding.conflict.ConflictExplainer;
import al.hackathon.onboarding.conflict.ConflictResolver;
import al.hackathon.onboarding.domain.CaseAnalysis;
import al.hackathon.onboarding.domain.ChecklistResult;
import al.hackathon.onboarding.domain.Conflict;
import al.hackathon.onboarding.domain.EmployeeCase;
import al.hackathon.onboarding.domain.EvidenceItem;
import al.hackathon.onboarding.domain.Fact;
import al.hackathon.onboarding.domain.Finding;
import al.hackathon.onboarding.domain.FindingType;
import al.hackathon.onboarding.domain.NextAction;
import al.hackathon.onboarding.domain.ReadinessAssessment;
import al.hackathon.onboarding.domain.Severity;
import al.hackathon.onboarding.input.CaseInputService;
import al.hackathon.onboarding.inputs.RoleInputStore;
import al.hackathon.onboarding.followup.FollowUpEvidence;
import al.hackathon.onboarding.extraction.EvidenceExtractionAgent;
import al.hackathon.onboarding.ingestion.IngestionAgent;
import al.hackathon.onboarding.planning.DraftWriter;
import al.hackathon.onboarding.planning.NextActionPlanner;
import al.hackathon.onboarding.readiness.ReadinessAgent;
import al.hackathon.onboarding.review.ReviewService;
import al.hackathon.onboarding.rules.CaseContext;
import al.hackathon.onboarding.rules.ChecklistEvaluator;
import al.hackathon.onboarding.rules.GapDetector;
import java.time.Instant;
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
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/**
 * Agent 8 — Orchestrator. Runs agents 1→6 for one employee, caches the result, and records an audit entry.
 * Agent 7 (human review) is driven by the coordinator through the UI, never by the pipeline.
 *
 * <pre>
 * Ingestion → Evidence Extractor → Gap Detector → Conflict Resolver → Readiness Assessor → Next-Action Planner
 * </pre>
 */
@Service
public class OnboardingPipeline {

    private static final Logger log = LoggerFactory.getLogger(OnboardingPipeline.class);

    private final IngestionAgent ingestion;
    private final EvidenceExtractionAgent extractor;
    private final GapDetector gaps;
    private final ChecklistEvaluator checklist;
    private final ConflictResolver resolver;
    private final ConflictExplainer explainer;
    private final ReadinessAgent readiness;
    private final NextActionPlanner planner;
    private final DraftWriter drafts;
    private final TraceRecorder traces;
    private final AiModeService ai;
    private final ReviewService review;
    private final AppProperties props;
    private final OnboardingConfig config;
    private final CaseInputService inputs;
    private final RoleInputStore roleInputs;
    private final FollowUpEvidence followUps;
    private final Map<String, CaseAnalysis> cache = new ConcurrentHashMap<>();

    public OnboardingPipeline(IngestionAgent ingestion, EvidenceExtractionAgent extractor, GapDetector gaps,
                              ChecklistEvaluator checklist, ConflictResolver resolver, ConflictExplainer explainer,
                              ReadinessAgent readiness, NextActionPlanner planner, DraftWriter drafts, TraceRecorder traces,
                              AiModeService ai, ReviewService review, AppProperties props, OnboardingConfig config,
                              CaseInputService inputs, RoleInputStore roleInputs,
                              FollowUpEvidence followUps) {
        this.ingestion = ingestion;
        this.extractor = extractor;
        this.gaps = gaps;
        this.checklist = checklist;
        this.resolver = resolver;
        this.explainer = explainer;
        this.readiness = readiness;
        this.planner = planner;
        this.drafts = drafts;
        this.traces = traces;
        this.ai = ai;
        this.review = review;
        this.props = props;
        this.config = config;
        this.inputs = inputs;
        this.roleInputs = roleInputs;
        this.followUps = followUps;
    }

    /**
     * Pre-computes every case on virtual threads so the dashboard opens instantly (also in AI mode).
     * {@code app.warm-up=false} skips it (tests that must not call a provider in the background).
     */
    @EventListener(value = ApplicationReadyEvent.class,
            condition = "@environment.getProperty('app.warm-up', 'true') == 'true'")
    public void warmUp() {
        Thread.ofVirtual().name("pipeline-warmup").start(() -> {
            long t = System.currentTimeMillis();
            analyzeAll();
            log.info("Pipeline warm-up finished for {} cases in {} ms ({})", cache.size(), System.currentTimeMillis() - t, ai.badge());
        });
    }

    public CaseAnalysis analysis(String caseId) {
        return cache.computeIfAbsent(caseId, this::run);
    }

    /** Re-runs the pipeline for one case (clears cached extractions and traces first). */
    public CaseAnalysis reanalyze(String caseId, String actor) {
        EmployeeCase employee = employee(caseId);
        extractor.evict(ingestion.evidenceFor(caseId));
        traces.clear(caseId);
        cache.remove(caseId);
        CaseAnalysis a = analysis(employee.caseId());
        review.log(actor, caseId, "REANALYZED", summary(a));
        return a;
    }

    /**
     * #60: re-runs one case after a stakeholder input. Unlike {@link #reanalyze} it keeps the cached LLM extractions of the
     * unchanged file evidence; the new input carries its own deterministic fact.
     */
    public CaseAnalysis refresh(String caseId, String actor) {
        employee(caseId);
        traces.clear(caseId);
        cache.remove(caseId);
        CaseAnalysis a = analysis(caseId);
        review.log(actor, caseId, "REANALYZED", summary(a));
        return a;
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
        // 1. Ingestion (files) + what people added in the app (#24: TL validations, Line Manager notes)
        List<EvidenceItem> files = ingestion.evidenceFor(caseId);
        //    + stakeholder inputs from the role dashboards (#60)
        RoleInputStore.CaseInputs roleIn = roleInputs.forCase(employee);
        //    + notes of completed follow-ups (#98)
        FollowUpEvidence.CaseFollowUps done = followUps.forCase(employee.caseId());
        List<EvidenceItem> evidence = java.util.stream.Stream.of(files, inputs.evidenceFor(caseId), roleIn.evidence(), done.evidence())
                .flatMap(List::stream).toList();
        // 2. Evidence Extractor (files only; app inputs are already structured claims)
        List<Fact> facts = java.util.stream.Stream.of(extractor.extract(employee, files), inputs.factsFor(caseId), roleIn.facts(), done.facts())
                .flatMap(List::stream).toList();
        CaseContext ctx = CaseContext.of(employee, evidence, facts, props, config);
        // 3. Gap Detector (+ checklist coverage)
        List<Finding> findings = gaps.detect(ctx);
        List<ChecklistResult> coverage = checklist.evaluate(ctx, findings);
        // 4. Conflict Resolver (rules decide, LLM explains)
        List<Conflict> conflicts = resolver.resolve(ctx).stream().map(c -> explainer.explain(ctx, c)).toList();
        // 5. Readiness Assessor (rules + LLM rationale)
        ReadinessAssessment assessment = readiness.assess(ctx, findings, conflicts, coverage);
        // 6. Next-Action Planner (rules + LLM drafts)
        List<NextAction> actions = drafts.rewrite(employee, planner.plan(ctx, findings, conflicts));

        Severity risk = findings.stream().map(Finding::severity)
                .reduce(conflicts.stream().map(Conflict::severity).reduce(Severity.LOW, Severity::max), Severity::max);
        boolean stale = findings.stream().anyMatch(f -> f.type() == FindingType.STALE_STATUS);
        CaseAnalysis a = new CaseAnalysis(employee, evidence, facts, findings, conflicts, ctx.access(), coverage, assessment,
                actions, risk, stale, traces.tracesFor(caseId), ai.mode().name(), Instant.now());
        log.info("Analysed {} in {} ms: risk={} findings={} conflicts={} suggested={}", caseId,
                System.currentTimeMillis() - start, risk, findings.size(), conflicts.size(), assessment.suggestedLevel());
        return a;
    }

    public List<CaseAnalysis> cached() {
        return cache.values().stream().sorted(riskOrder()).toList();
    }

    private static String summary(CaseAnalysis a) {
        return "risk=" + a.risk() + ", findings=" + a.findings().size() + ", conflicts=" + a.conflicts().size()
                + ", suggested=" + a.readiness().suggestedLevel() + " (" + a.readiness().confidence() + "), aiMode=" + a.aiMode();
    }
}
