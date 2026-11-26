package al.hackathon.onboarding.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/** Issue #53: the schema comes from Flyway (not Hibernate) and Hibernate validates it, here on the H2 default. */
@SpringBootTest
@ActiveProfiles("test")
class FlywayMigrationTest {

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void v1MigrationIsAppliedAndHibernateValidatedIt() {
        // If Hibernate's validation had failed, the context would not have started.
        var applied = jdbc.queryForList(
                "SELECT \"version\" FROM \"flyway_schema_history\" WHERE \"success\" = TRUE ORDER BY \"installed_rank\"", String.class);
        assertThat(applied).contains("1");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM coordinator_decision", Integer.class)).isNotNull();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_event", Integer.class)).isNotNull();
    }
}
