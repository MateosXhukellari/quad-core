package al.hackathon.onboarding.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import al.hackathon.onboarding.domain.CaseAnalysis;
import al.hackathon.onboarding.domain.CoordinatorDecision;
import al.hackathon.onboarding.domain.DecisionRequest;
import al.hackathon.onboarding.domain.DecisionType;
import al.hackathon.onboarding.domain.ReadinessLevel;
import al.hackathon.onboarding.pipeline.OnboardingPipeline;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class ReviewServiceTest {

    @Autowired
    ReviewService review;

    @Autowired
    OnboardingPipeline pipeline;

    @Autowired
    DecisionRepository decisions;

    @Autowired
    AuditRepository audit;

    CaseAnalysis eva;

    @BeforeEach
    void setUp() {
        decisions.deleteAll();
        audit.deleteAll();
        eva = pipeline.analysis("ONB-005");
    }

    @Test
    void overrideWithoutAReasonIsRejected() {
        for (String reason : new String[] {null, "", "   ", "too short"}) {
            assertThatThrownBy(() -> review.decide(eva,
                    new DecisionRequest(DecisionType.OVERRIDE, ReadinessLevel.FINAL_READY, reason, "Ana")))
                    .isInstanceOf(HumanReview.InvalidDecisionException.class)
                    .hasMessageContaining("reason");
        }
        assertThat(decisions.count()).isZero();
        assertThat(audit.count()).isZero();
    }

    @Test
    void overrideWithoutALevelAndRequestInfoWithoutAReasonAreRejected() {
        assertThatThrownBy(() -> review.decide(eva, new DecisionRequest(DecisionType.OVERRIDE, null, "Observed it myself today", "Ana")))
                .isInstanceOf(HumanReview.InvalidDecisionException.class);
        assertThatThrownBy(() -> review.decide(eva, new DecisionRequest(DecisionType.REQUEST_INFO, null, null, "Ana")))
                .isInstanceOf(HumanReview.InvalidDecisionException.class);
        assertThatThrownBy(() -> review.decide(eva, new DecisionRequest(null, null, null, "Ana")))
                .isInstanceOf(HumanReview.InvalidDecisionException.class);
    }

    @Test
    void acceptStoresTheAiSuggestionSnapshotUserAndTimestamp() {
        CoordinatorDecision d = review.decide(eva, new DecisionRequest(DecisionType.ACCEPT, null, null, "Ana Coordinator"));
        assertThat(d.id()).isNotNull();
        assertThat(d.decidedLevel()).isEqualTo(ReadinessLevel.READY_WITH_SUPPORT);
        assertThat(d.aiSuggestedLevel()).isEqualTo(ReadinessLevel.READY_WITH_SUPPORT);
        assertThat(d.aiConfidence()).isEqualTo(eva.readiness().confidence());
        assertThat(d.aiSnapshot()).contains("suggested=READY_WITH_SUPPORT", "ONB-005-CONFLICT-READINESS", "aiMode=OFFLINE");
        assertThat(d.decidedBy()).isEqualTo("Ana Coordinator");
        assertThat(d.decidedAt()).isNotNull();
        assertThat(d.agreesWithAi()).isTrue();

        assertThat(audit.findByCaseIdOrderByAtDescIdDesc("ONB-005")).singleElement().satisfies(e -> {
            assertThat(e.getEventType()).isEqualTo("DECISION_ACCEPT");
            assertThat(e.getActor()).isEqualTo("Ana Coordinator");
            assertThat(e.getDetails()).contains("AI suggested Ready with Support");
        });
    }

    @Test
    void officialStatusChangesOnlyThroughADecisionAndNeverTouchesTheTracker() {
        assertThat(review.officialDecision("ONB-005")).isEmpty();
        review.decide(eva, new DecisionRequest(DecisionType.OVERRIDE, ReadinessLevel.PARTIALLY_READY,
                "Two complex scenarios are still open per EV-03", "Ana"));
        review.decide(eva, new DecisionRequest(DecisionType.REQUEST_INFO, null, "Ask Luca for the KT plan", "Ana"));

        assertThat(review.officialDecision("ONB-005")).hasValueSatisfying(d -> {
            assertThat(d.decisionType()).isEqualTo(DecisionType.OVERRIDE);
            assertThat(d.decidedLevel()).isEqualTo(ReadinessLevel.PARTIALLY_READY);
            assertThat(d.agreesWithAi()).isFalse();
            assertThat(d.trackerStatusAtDecision()).isEqualTo("Ready with Support");
        });
        assertThat(review.history("ONB-005")).extracting(CoordinatorDecision::decisionType)
                .containsExactly(DecisionType.REQUEST_INFO, DecisionType.OVERRIDE);
        assertThat(pipeline.reanalyze("ONB-005").employee().trackerStatus()).isEqualTo("Ready with Support");
    }
}
