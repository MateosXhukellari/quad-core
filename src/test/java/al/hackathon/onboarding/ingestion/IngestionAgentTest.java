package al.hackathon.onboarding.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import al.hackathon.onboarding.domain.EvidenceItem;
import al.hackathon.onboarding.domain.EvidenceType;
import al.hackathon.onboarding.domain.MovementType;
import al.hackathon.onboarding.domain.SourceRole;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class IngestionAgentTest {

    private final FileIngestionAgent agent = new FileIngestionAgent();

    @Test
    void loadsTenCasesAndEightEvidenceItemsPlusTrackerRows() {
        assertThat(agent.cases()).hasSize(10);
        assertThat(agent.allEvidence()).hasSize(18);
        assertThat(agent.allEvidence()).filteredOn(e -> e.type() != EvidenceType.TRACKER_ROW).hasSize(8);
        assertThat(agent.validationProblems()).isEmpty();
    }

    @Test
    void linksEvidenceToTheRightEmployee() {
        assertThat(agent.evidenceFor("ONB-002")).extracting(EvidenceItem::id).containsExactly("EV-01", "EV-02", "TRK-ONB-002");
        assertThat(agent.evidenceFor("ONB-005")).extracting(EvidenceItem::id).contains("EV-03", "EV-04");
        assertThat(agent.evidenceFor("ONB-006")).extracting(EvidenceItem::id).contains("EV-08");
        assertThat(agent.evidenceFor("ONB-009")).extracting(EvidenceItem::id).contains("EV-05");
    }

    @Test
    void normalisesWithoutFixingData() {
        var nora = agent.findCase("ONB-003").orElseThrow();
        assertThat(nora.project()).isNull();
        assertThat(nora.movement()).isEqualTo(MovementType.NEW_HIRE);
        assertThat(nora.lastUpdate()).isEqualTo(LocalDate.of(2026, 9, 30));
        assertThat(agent.findCase("ONB-004").orElseThrow().manager()).isNull();
        var ev2 = agent.allEvidence().stream().filter(e -> e.id().equals("EV-02")).findFirst().orElseThrow();
        assertThat(ev2.fromRole()).isEqualTo(SourceRole.ACCESS_SUPPORT);
        assertThat(ev2.inReplyTo()).isEqualTo("EV-01");
    }

    @Test
    void trackerRowIsCitableEvidence() {
        var row = agent.evidenceFor("ONB-003").stream().filter(e -> e.type() == EvidenceType.TRACKER_ROW).findFirst().orElseThrow();
        assertThat(row.body()).contains("Project: (missing)").contains("Status: On Track");
    }

    @Test
    void trackerStatusBecomesALowAuthorityClaimOnlyWhenItNamesALevel() {
        assertThat(TrackerFacts.derive(agent.findCase("ONB-005").orElseThrow())).singleElement()
                .satisfies(f -> assertThat(f.sourceRole()).isEqualTo(SourceRole.PMO_TRACKER));
        assertThat(TrackerFacts.derive(agent.findCase("ONB-008").orElseThrow())).as("Blocked is not a level").isEmpty();
    }

    @Test
    void malformedInputIsReportedNotThrown() {
        assertThatCode(() -> new FileIngestionAgent("malformed/employees.json", "classpath:malformed/evidence/*.md"))
                .doesNotThrowAnyException();
        var bad = new FileIngestionAgent("malformed/employees.json", "classpath:malformed/evidence/*.md");
        assertThat(bad.cases()).hasSize(2);
        assertThat(bad.findCase("BAD-001").orElseThrow().startDate()).isNull();
        assertThat(bad.findCase("BAD-002").orElseThrow().project()).isNull();
        assertThat(bad.validationProblems()).anyMatch(p -> p.contains("BAD-001: startDate '05-Oct-26'"))
                .anyMatch(p -> p.contains("unknown movement type"))
                .anyMatch(p -> p.contains("lastUpdate missing"))
                .anyMatch(p -> p.contains("missing caseId"))
                .anyMatch(p -> p.contains("references unknown case NOPE-999"))
                .anyMatch(p -> p.contains("unknown type 'SMOKE_SIGNAL'"))
                .anyMatch(p -> p.contains("missing front-matter field 'id'"));
        assertThat(bad.allEvidence()).extracting(EvidenceItem::id).contains("EV-X1");
    }
}
