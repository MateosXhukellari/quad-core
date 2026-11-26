package al.hackathon.onboarding.ai;

import static org.assertj.core.api.Assertions.assertThat;

import al.hackathon.onboarding.TestFixtures;
import al.hackathon.onboarding.conflict.ConflictExplainer;
import al.hackathon.onboarding.domain.Claim;
import al.hackathon.onboarding.domain.Conflict;
import al.hackathon.onboarding.domain.Confidence;
import al.hackathon.onboarding.domain.EmployeeCase;
import al.hackathon.onboarding.domain.EvidenceRef;
import al.hackathon.onboarding.domain.FactOrigin;
import al.hackathon.onboarding.domain.LlmTrace;
import al.hackathon.onboarding.domain.NextAction;
import al.hackathon.onboarding.domain.ReadinessAssessment;
import al.hackathon.onboarding.domain.ReadinessLevel;
import al.hackathon.onboarding.domain.Severity;
import al.hackathon.onboarding.domain.SourceRole;
import al.hackathon.onboarding.extraction.EvidenceExtractionAgent;
import al.hackathon.onboarding.ingestion.IngestionAgent;
import al.hackathon.onboarding.planning.DraftWriter;
import al.hackathon.onboarding.readiness.ReadinessRationaleWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * #31 real-key smoke run. Skipped unless {@code ANTHROPIC_API_KEY} is set. Simulates the LIVE warm-up: extraction for
 * all 10 cases in parallel, plus one conflict explanation (Eva), one readiness rationale and one draft (Leo).
 * Writes the evaluation table to {@code target/ai-evaluation.md} for SPEC.md → Evaluation.
 *
 * <pre>ANTHROPIC_API_KEY=... ./mvnw -Dtest=LiveAiEvaluationTest test</pre>
 */
@SpringBootTest(properties = "app.ai.mode=auto")
@ActiveProfiles("test")
@EnabledIfEnvironmentVariable(named = "ANTHROPIC_API_KEY", matches = ".+")
class LiveAiEvaluationTest {

    @Autowired AiModeService mode;
    @Autowired IngestionAgent ingestion;
    @Autowired EvidenceExtractionAgent extraction;
    @Autowired ConflictExplainer conflictExplainer;
    @Autowired ReadinessRationaleWriter rationaleWriter;
    @Autowired DraftWriter draftWriter;
    @Autowired TraceRecorder traces;
    @Autowired AiEvaluation evaluation;

    @Test
    void liveWarmUpPassesWithoutRateLimits() throws Exception {
        assertThat(mode.mode()).isEqualTo(AiMode.LIVE);
        List<Future<?>> work = new ArrayList<>();
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (EmployeeCase c : ingestion.cases()) {
                work.add(pool.submit(() -> extraction.extract(c, ingestion.evidenceFor(c.caseId()))));
            }
            work.add(pool.submit(() -> conflictExplainer.explain(TestFixtures.context("ONB-005"), evaConflict())));
            work.add(pool.submit(() -> rationaleWriter.explain(TestFixtures.context("ONB-002"), leoAssessment())));
            work.add(pool.submit(() -> draftWriter.rewrite(ingestion.findCase("ONB-002").orElseThrow(), List.of(leoAction()))));
        }
        for (Future<?> f : work) {
            f.get();
        }

        String table = evaluation.markdown();
        Files.createDirectories(Path.of("target"));
        Files.writeString(Path.of("target/ai-evaluation.md"), table);
        System.out.println(table);

        List<LlmTrace> all = traces.all();
        assertThat(all).noneMatch(t -> "RATE_LIMITED".equals(t.outcome()));
        assertThat(all).filteredOn(t -> "OK".equals(t.outcome())).isNotEmpty()
                .allMatch(t -> t.inputTokens() != null && t.inputTokens() > 0 && t.latencyMs() > 0);
        assertThat(evaluation.summary().peakConcurrent()).isLessThanOrEqualTo(evaluation.summary().maxConcurrent());
    }

    private static Conflict evaConflict() {
        LocalDate d = LocalDate.of(2026, 10, 13);
        return new Conflict("C-1", "ONB-005", "TECHNICAL_READINESS", "Technical readiness", ReadinessLevel.READY_WITH_SUPPORT,
                new Claim(ReadinessLevel.READY_WITH_SUPPORT, SourceRole.TECHNICAL_LEAD, 100, d, "EV-03",
                        "The Technical Lead classifies her as Ready with Support."),
                List.of(), List.of(new Claim(ReadinessLevel.FINAL_READY, SourceRole.LINE_MANAGER, 60, d, "EV-04",
                        "The Line Manager considers onboarding closed.")),
                "authority: Technical Lead > Line Manager", Severity.HIGH, false, null, null, null);
    }

    private static ReadinessAssessment leoAssessment() {
        return new ReadinessAssessment(ReadinessLevel.SUPPORTED_EXECUTION, Confidence.MEDIUM, "Access incomplete caps the level",
                List.of(), List.of(new EvidenceRef("EV-02", "Orion Portal is still awaiting application-owner approval.",
                        "Access Support · 2026-10-14")),
                List.of("Technical-owner validation"), List.of("ACCESS_INCOMPLETE caps at Supported Execution"),
                "Orion Portal and Helix Service Desk are not usable yet [EV-02].", FactOrigin.RULE);
    }

    private static NextAction leoAction() {
        return new NextAction("A-1", "ONB-002", "Leo Marin", "Chase Access Support for Leo's Orion Portal approval",
                SourceRole.ACCESS_SUPPORT, "Access Support", null, LocalDate.of(2026, 10, 15), Severity.HIGH, List.of("F-1"),
                "Please chase the Orion Portal approval for Leo.", FactOrigin.RULE);
    }
}
