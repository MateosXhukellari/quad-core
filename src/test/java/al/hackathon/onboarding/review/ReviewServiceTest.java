package al.hackathon.onboarding.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import al.hackathon.onboarding.domain.DecisionRequest;
import al.hackathon.onboarding.domain.DecisionType;
import al.hackathon.onboarding.domain.ReadinessLevel;
import al.hackathon.onboarding.ingestion.IngestionAgent;
import al.hackathon.onboarding.pipeline.OnboardingPipeline;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

/** Issue #11 — the human decides; every decision is audited with the AI suggestion it was made against. */
@SpringBootTest
@ActiveProfiles("test")
@DirtiesContext
class ReviewServiceTest {

    @Autowired
    HumanReview review;
    @Autowired
    ReviewService service;
    @Autowired
    OnboardingPipeline pipeline;
    @Autowired
    IngestionAgent ingestion;
    @Autowired
    AuditRepository audit;

    @Test
    void overrideWithoutReasonIsRejected() {
        var eva = pipeline.analysis("ONB-005");
        assertThatThrownBy(() -> review.decide(eva, new DecisionRequest(DecisionType.OVERRIDE, ReadinessLevel.FINAL_READY, "", "Coordinator")))
                .isInstanceOf(HumanReview.InvalidDecisionException.class).hasMessageContaining("reason");
        assertThatThrownBy(() -> review.decide(eva, new DecisionRequest(DecisionType.OVERRIDE, null, "Long enough reason", "Coordinator")))
                .isInstanceOf(HumanReview.InvalidDecisionException.class).hasMessageContaining("level");
        assertThat(review.history("ONB-005")).isEmpty();
    }

    @Test
    void requestInfoNeedsAReasonAndDoesNotChangeTheStatus() {
        var leo = pipeline.analysis("ONB-002");
        assertThatThrownBy(() -> review.decide(leo, new DecisionRequest(DecisionType.REQUEST_INFO, null, " ", "Coordinator")))
                .isInstanceOf(HumanReview.InvalidDecisionException.class);
        var d = review.decide(leo, new DecisionRequest(DecisionType.REQUEST_INFO, null, "Ask Access Support for an Orion ETA", "Mila PMO"));
        assertThat(d.decidedLevel()).isNull();
        assertThat(review.officialDecision("ONB-002")).isEmpty();
    }

    @Test
    void acceptStoresTheAiSnapshotAndBecomesOfficial() {
        var owen = pipeline.analysis("ONB-010");
        var d = review.decide(owen, new DecisionRequest(DecisionType.ACCEPT, null, null, "Coordinator"));
        assertThat(d.decidedLevel()).isEqualTo(ReadinessLevel.PARTIALLY_READY);
        assertThat(d.aiSuggestedLevel()).isEqualTo(ReadinessLevel.PARTIALLY_READY);
        assertThat(d.aiSnapshot()).contains("suggested=PARTIALLY_READY").contains("ONB-010-CONFLICT-READINESS");
        assertThat(d.trackerStatusAtDecision()).isEqualTo("Partially Ready");
        assertThat(review.officialDecision("ONB-010")).hasValueSatisfying(o -> assertThat(o.id()).isEqualTo(d.id()));
        assertThat(audit.findByCaseIdOrderByAtDescIdDesc("ONB-010")).anyMatch(e -> e.getEventType().equals("DECISION_ACCEPT")
                && e.getDetails().contains("AI suggested Partially Ready"));
    }

    @Test
    void overrideWithReasonIsAuditedAndTheTrackerDataIsNeverModified() {
        var eva = pipeline.analysis("ONB-005");
        var d = review.decide(eva, new DecisionRequest(DecisionType.OVERRIDE, ReadinessLevel.PARTIALLY_READY,
                "Two complex scenarios still open; keep closer support", "Coordinator"));
        assertThat(d.agreesWithAi()).isFalse();
        assertThat(review.officialDecision("ONB-005")).hasValueSatisfying(o -> assertThat(o.decidedLevel()).isEqualTo(ReadinessLevel.PARTIALLY_READY));
        assertThat(ingestion.findCase("ONB-005").orElseThrow().trackerStatus()).isEqualTo("Ready with Support");
        assertThat(service.recentAudit()).anyMatch(e -> e.getEventType().equals("DECISION_OVERRIDE"));
    }
}
