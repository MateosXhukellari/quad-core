package al.hackathon.onboarding;

import al.hackathon.onboarding.config.AppProperties;
import al.hackathon.onboarding.config.OnboardingConfig;
import al.hackathon.onboarding.domain.EmployeeCase;
import al.hackathon.onboarding.domain.EvidenceItem;
import al.hackathon.onboarding.domain.Fact;
import al.hackathon.onboarding.ingestion.TrackerFacts;
import al.hackathon.onboarding.config.Json;
import al.hackathon.onboarding.domain.FactOrigin;
import al.hackathon.onboarding.ingestion.FileIngestionAgent;
import al.hackathon.onboarding.rules.CaseContext;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/** Builds real case contexts from the dataset + hand-written facts, without starting Spring or any LLM. */
public final class TestFixtures {

    public static final AppProperties PROPS = AppProperties.defaults();
    public static final OnboardingConfig CONFIG = new OnboardingConfig();
    public static final FileIngestionAgent INGESTION = new FileIngestionAgent();

    /** Test copy of the hand-written extractions (same content as data/fixtures/extractions.json). */
    record FactFile(List<Fact> facts) {
    }

    public static final List<Fact> FACTS = Json.readClasspath("test-data/facts.json", FactFile.class).facts().stream()
            .map(f -> f.withOrigin(FactOrigin.FIXTURE)).toList();

    private TestFixtures() {
    }

    public static CaseContext context(String caseId) {
        return context(caseId, e -> e);
    }

    /** Context for a case whose tracker row is modified (e.g. to test a rule's negative path). */
    public static CaseContext context(String caseId, UnaryOperator<EmployeeCase> change) {
        EmployeeCase e = change.apply(INGESTION.findCase(caseId).orElseThrow());
        List<EvidenceItem> evidence = INGESTION.evidenceFor(caseId);
        List<Fact> facts = new ArrayList<>(TrackerFacts.derive(e));
        evidence.forEach(i -> FACTS.stream().filter(f -> f.evidenceId().equals(i.id())).forEach(facts::add));
        return CaseContext.of(e, evidence, facts, PROPS, CONFIG);
    }

    public static EmployeeCase withStatus(EmployeeCase e, String status) {
        return new EmployeeCase(e.caseId(), e.name(), e.startDate(), e.movement(), e.project(), e.manager(), status, e.lastUpdate());
    }

    public static EmployeeCase withLastUpdate(EmployeeCase e, java.time.LocalDate d) {
        return new EmployeeCase(e.caseId(), e.name(), e.startDate(), e.movement(), e.project(), e.manager(), e.trackerStatus(), d);
    }
}
