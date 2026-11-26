package al.hackathon.onboarding.review;

import al.hackathon.onboarding.domain.CaseAnalysis;
import al.hackathon.onboarding.domain.CoordinatorDecision;
import al.hackathon.onboarding.domain.DecisionRequest;
import al.hackathon.onboarding.domain.DecisionType;
import al.hackathon.onboarding.domain.ReadinessLevel;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Agent 7 — Human Review. The ONLY way the official readiness status changes. Validates the coordinator's input
 * (override and request-info need a reason) and writes an immutable decision + audit entry, including the AI
 * suggestion at the time of the decision.
 */
@Service
public class ReviewService implements HumanReview {

    private final DecisionRepository decisions;
    private final AuditRepository audit;
    private final Clock clock;

    public ReviewService(DecisionRepository decisions, AuditRepository audit) {
        this.decisions = decisions;
        this.audit = audit;
        this.clock = Clock.systemUTC();
    }

    @Override
    @Transactional
    public CoordinatorDecision decide(CaseAnalysis analysis, DecisionRequest req) {
        if (req.type() == null) {
            throw new InvalidDecisionException("Choose Accept, Override or Request more info.");
        }
        String who = req.decidedBy() == null || req.decidedBy().isBlank() ? "Coordinator" : req.decidedBy().strip();
        String reason = req.reason() == null ? "" : req.reason().strip();
        ReadinessLevel suggested = analysis.readiness().suggestedLevel();
        ReadinessLevel decided = switch (req.type()) {
            case ACCEPT -> suggested;
            case OVERRIDE -> {
                if (req.overrideLevel() == null) {
                    throw new InvalidDecisionException("Override needs a readiness level.");
                }
                if (reason.length() < 10) {
                    throw new InvalidDecisionException("Override needs a reason (at least 10 characters).");
                }
                yield req.overrideLevel();
            }
            case REQUEST_INFO -> {
                if (reason.length() < 5) {
                    throw new InvalidDecisionException("Say what information is needed and from whom.");
                }
                yield null;
            }
        };
        String snapshot = "suggested=" + suggested + "; confidence=" + analysis.readiness().confidence()
                + "; risk=" + analysis.risk() + "; findings=" + analysis.findings().stream().map(f -> f.id()).toList()
                + "; conflicts=" + analysis.conflicts().stream().map(c -> c.id() + "→" + c.resolvedLevel()).toList()
                + "; aiMode=" + analysis.aiMode() + "; analyzedAt=" + analysis.analyzedAt();
        Instant now = Instant.now(clock);
        DecisionEntity d = decisions.save(new DecisionEntity(analysis.caseId(), req.type(), decided, reason, who, now,
                suggested, analysis.readiness().confidence(), truncate(snapshot), analysis.employee().trackerStatus()));
        audit.save(new AuditEvent(now, who, analysis.caseId(), "DECISION_" + req.type(),
                truncate((decided == null ? "no status change" : "official level → " + decided.label())
                        + " (AI suggested " + suggested.label() + ")" + (reason.isEmpty() ? "" : "; reason: " + reason))));
        return d.toRecord();
    }

    /** Latest decision that set a level (REQUEST_INFO does not change the status). */
    @Override
    public Optional<CoordinatorDecision> officialDecision(String caseId) {
        return decisions.findFirstByCaseIdAndDecisionTypeNotOrderByDecidedAtDescIdDesc(caseId, DecisionType.REQUEST_INFO)
                .map(DecisionEntity::toRecord);
    }

    @Override
    public List<CoordinatorDecision> history(String caseId) {
        return decisions.findByCaseIdOrderByDecidedAtDescIdDesc(caseId).stream().map(DecisionEntity::toRecord).toList();
    }

    @Transactional
    public void log(String actor, String caseId, String type, String details) {
        audit.save(new AuditEvent(Instant.now(clock), actor, caseId, type, truncate(details)));
    }

    public List<AuditEvent> recentAudit() {
        return audit.findTop200ByOrderByAtDescIdDesc();
    }

    private static String truncate(String s) {
        return s == null || s.length() <= 3900 ? s : s.substring(0, 3900) + "…";
    }
}
