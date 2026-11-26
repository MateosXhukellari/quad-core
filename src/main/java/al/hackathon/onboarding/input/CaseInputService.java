package al.hackathon.onboarding.input;

import al.hackathon.onboarding.config.AppProperties;
import al.hackathon.onboarding.domain.Confidence;
import al.hackathon.onboarding.domain.EvidenceItem;
import al.hackathon.onboarding.domain.EvidenceType;
import al.hackathon.onboarding.domain.Fact;
import al.hackathon.onboarding.domain.FactOrigin;
import al.hackathon.onboarding.domain.FactType;
import al.hackathon.onboarding.domain.ReadinessLevel;
import al.hackathon.onboarding.domain.SourceRole;
import al.hackathon.onboarding.review.HumanReview;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Turns what people add in the app into evidence the pipeline already understands:
 * <ul>
 *   <li>a Technical Lead's validation → evidence {@code TV-<n>} from {@link SourceRole#TECHNICAL_LEAD} plus a
 *       {@code READINESS_CLAIM} fact on "Technical readiness", which the Conflict Resolver weighs highest (authority
 *       matrix). It is evidence, not the decision: the PMO Coordinator still makes the official call.</li>
 *   <li>a Line Manager's blocker note → evidence {@code LM-<n>} from {@link SourceRole#LINE_MANAGER} (shown in the
 *       evidence list; no fact is invented from free text).</li>
 * </ul>
 * Dated with the dataset's "today" ({@code app.reference-date}) so the rules compare like with like.
 */
@Service
public class CaseInputService {

    static final String SUBJECT = "Technical readiness";

    private final CaseInputRepository repository;
    private final AppProperties props;

    public CaseInputService(CaseInputRepository repository, AppProperties props) {
        this.repository = repository;
        this.props = props;
    }

    @Transactional
    public CaseInput recordValidation(String caseId, ReadinessLevel level, String note, String author, String role) {
        if (level == null || level == ReadinessLevel.CANNOT_ASSESS || level == ReadinessLevel.NOT_STARTED) {
            throw new HumanReview.InvalidDecisionException("Choose the readiness level you validated.");
        }
        String text = note == null ? "" : note.strip();
        if (text.length() < 10) {
            throw new HumanReview.InvalidDecisionException("Describe the observed execution behind the validation (at least 10 characters).");
        }
        return repository.save(new CaseInput(caseId, CaseInput.Kind.TECH_VALIDATION, level, limit(text), author, role, Instant.now()));
    }

    @Transactional
    public CaseInput addBlockerNote(String caseId, String note, String author, String role) {
        String text = note == null ? "" : note.strip();
        if (text.length() < 5) {
            throw new HumanReview.InvalidDecisionException("Describe the practical blocker (at least 5 characters).");
        }
        return repository.save(new CaseInput(caseId, CaseInput.Kind.BLOCKER_NOTE, null, limit(text), author, role, Instant.now()));
    }

    public List<CaseInput> inputs(String caseId) {
        return repository.findByCaseIdOrderByCreatedAtAscIdAsc(caseId);
    }

    public List<EvidenceItem> evidenceFor(String caseId) {
        return inputs(caseId).stream().map(i -> evidence(i)).toList();
    }

    public List<Fact> factsFor(String caseId) {
        return inputs(caseId).stream()
                .filter(i -> i.getKind() == CaseInput.Kind.TECH_VALIDATION)
                .map(i -> new Fact(id(i), caseId, FactType.READINESS_CLAIM, SUBJECT, i.getLevel().name(),
                        SourceRole.TECHNICAL_LEAD, props.referenceDate(), quote(i), Confidence.HIGH, FactOrigin.HUMAN))
                .toList();
    }

    static String id(CaseInput i) {
        return (i.getKind() == CaseInput.Kind.TECH_VALIDATION ? "TV-" : "LM-") + i.getId();
    }

    /** The sentence cited by the readiness claim; it is part of the evidence body, so the UI can highlight it. */
    static String quote(CaseInput i) {
        return "The Technical Lead validates technical readiness as " + i.getLevel().label() + ".";
    }

    private EvidenceItem evidence(CaseInput i) {
        boolean validation = i.getKind() == CaseInput.Kind.TECH_VALIDATION;
        String body = validation
                ? quote(i) + " Observed: " + i.getText() + " (recorded in the app by " + i.getAuthor() + ")"
                : "Practical blocker reported by the Line Manager: " + i.getText() + " (recorded in the app by " + i.getAuthor() + ")";
        return new EvidenceItem(id(i), EvidenceType.UPDATE, props.referenceDate(),
                validation ? SourceRole.TECHNICAL_LEAD : SourceRole.LINE_MANAGER, SourceRole.PMO_COORDINATOR, i.getCaseId(),
                null, null, validation ? "Technical validation (in app)" : "Blocker note (in app)", body);
    }

    private static String limit(String s) {
        return s.length() <= 1500 ? s : s.substring(0, 1500);
    }
}
