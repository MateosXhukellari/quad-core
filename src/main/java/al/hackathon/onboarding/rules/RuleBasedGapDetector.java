package al.hackathon.onboarding.rules;

import al.hackathon.onboarding.domain.Finding;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Component;

/** Agent 3 — Gap Detector (deterministic). Runs every {@link GapRule} and sorts findings by severity. */
@Component
public class RuleBasedGapDetector implements GapDetector {

    private final List<GapRule> rules;

    public RuleBasedGapDetector(List<GapRule> rules) {
        this.rules = List.copyOf(rules);
    }

    public static RuleBasedGapDetector withAllRules() {
        return new RuleBasedGapDetector(List.of(new MissingProjectRule(), new MissingManagerRule(), new StaleStatusRule(),
                new UnansweredRequestRule(), new AccessIncompleteRule(), new UnverifiedStatusRule(),
                new NoReadinessDateRule(), new NoKtEvidenceRule()));
    }

    @Override
    public List<Finding> detect(CaseContext ctx) {
        return rules.stream()
                .flatMap(r -> r.evaluate(ctx).stream())
                .sorted(Comparator.comparing(Finding::severity).reversed().thenComparing(Finding::id))
                .toList();
    }

    public List<GapRule> rules() {
        return rules;
    }
}
