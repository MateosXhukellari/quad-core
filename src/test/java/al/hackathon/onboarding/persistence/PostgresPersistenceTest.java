package al.hackathon.onboarding.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import al.hackathon.onboarding.domain.DecisionRequest;
import al.hackathon.onboarding.domain.DecisionType;
import al.hackathon.onboarding.domain.ReadinessLevel;
import al.hackathon.onboarding.pipeline.OnboardingPipeline;
import al.hackathon.onboarding.review.AuditRepository;
import al.hackathon.onboarding.review.HumanReview;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Issue #53: the same Flyway migrations and the human-review flow on a real PostgreSQL.
 * Runs in CI (GitHub runners have Docker); skipped automatically on machines without Docker.
 */
@SpringBootTest
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class PostgresPersistenceTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    OnboardingPipeline pipeline;
    @Autowired
    HumanReview review;
    @Autowired
    AuditRepository audit;

    @Test
    void runsOnPostgresWithFlywaySchema() {
        assertThat(jdbc.queryForObject("SELECT version()", String.class)).startsWith("PostgreSQL");
        assertThat(jdbc.queryForList("SELECT version FROM flyway_schema_history WHERE success", String.class)).contains("1");
    }

    @Test
    void decisionsAndAuditArePersistedInPostgres() {
        var owen = pipeline.analysis("ONB-010");
        var decision = review.decide(owen, new DecisionRequest(DecisionType.ACCEPT, null, null, "Coordinator"));

        assertThat(decision.id()).isNotNull();
        assertThat(review.officialDecision("ONB-010")).get()
                .satisfies(d -> assertThat(d.decidedLevel()).isEqualTo(ReadinessLevel.PARTIALLY_READY));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM coordinator_decision WHERE case_id = 'ONB-010'", Integer.class))
                .isEqualTo(1);
        assertThat(audit.count()).isPositive();
    }
}
