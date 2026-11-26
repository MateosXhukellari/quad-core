package al.hackathon.onboarding.followup;

import al.hackathon.onboarding.config.AppProperties;
import al.hackathon.onboarding.domain.Confidence;
import al.hackathon.onboarding.domain.EvidenceItem;
import al.hackathon.onboarding.domain.EvidenceType;
import al.hackathon.onboarding.domain.Fact;
import al.hackathon.onboarding.domain.FactOrigin;
import al.hackathon.onboarding.domain.FactType;
import al.hackathon.onboarding.domain.FindingType;
import al.hackathon.onboarding.domain.SourceRole;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * #98: what DONE follow-ups add to a case: evidence {@code FU-<id>} with the note, and one structured fact per linked
 * finding the rules can re-check (access → ACCESS_STATE USABLE from the owner role; blocked-without-reason → BLOCKER).
 * Read by the pipeline on every run; the rules then decide what is resolved.
 */
@Component
public class FollowUpEvidence {

    private final FollowUpRepository repository;
    private final AppProperties props;

    public FollowUpEvidence(FollowUpRepository repository, AppProperties props) {
        this.repository = repository;
        this.props = props;
    }

    public record CaseFollowUps(List<EvidenceItem> evidence, List<Fact> facts) {
    }

    public CaseFollowUps forCase(String caseId) {
        List<EvidenceItem> evidence = new ArrayList<>();
        List<Fact> facts = new ArrayList<>();
        for (FollowUpEntity f : repository.findByCaseIdOrderByCreatedAtAscIdAsc(caseId)) {
            if (f.getStatus() != FollowUpStatus.DONE) {
                continue;
            }
            String id = evidenceId(f);
            String quote = f.getDoneNote();
            boolean onBehalf = "PMO_ON_BEHALF".equals(OwnerRoles.closableBy(f.getOwnerRole()));
            String body = "Follow-up \"" + f.getTitle() + "\" marked done by " + f.getDoneBy()
                    + (onBehalf ? " on behalf of " + f.getOwnerRole().label() : " (" + f.getOwnerRole().label() + ")")
                    + ": " + quote;
            evidence.add(new EvidenceItem(id, EvidenceType.UPDATE, props.referenceDate(),
                    onBehalf ? SourceRole.PMO_COORDINATOR : f.getOwnerRole(), SourceRole.PMO_COORDINATOR, caseId,
                    null, null, "Follow-up done (in app)", body));
            for (String system : f.getDoneSystems()) {
                facts.add(fact(id, caseId, FactType.ACCESS_STATE, system, "USABLE", f.getOwnerRole(), quote));
            }
            for (String findingId : f.getLinkedFindingIds()) {
                if (findingId.contains("-" + FindingType.UNVERIFIED_STATUS.name())) {
                    facts.add(fact(id, caseId, FactType.BLOCKER, findingId, "RESOLVED", f.getOwnerRole(), quote));
                }
            }
        }
        return new CaseFollowUps(List.copyOf(evidence), List.copyOf(facts));
    }

    private Fact fact(String id, String caseId, FactType type, String subject, String value, SourceRole role, String quote) {
        return new Fact(id, caseId, type, subject, value, role, props.referenceDate(), quote, Confidence.HIGH, FactOrigin.HUMAN);
    }

    static String evidenceId(FollowUpEntity f) {
        return "FU-" + f.getId();
    }
}
