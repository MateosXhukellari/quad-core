package al.hackathon.onboarding.rules;

import al.hackathon.onboarding.domain.EvidenceItem;
import al.hackathon.onboarding.domain.Fact;
import al.hackathon.onboarding.domain.FactType;
import al.hackathon.onboarding.domain.Finding;
import al.hackathon.onboarding.domain.FindingType;
import al.hackathon.onboarding.domain.Severity;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * A REQUEST with no reply after more than {@code app.unanswered-business-days} (default 3) business days.
 * A reply is an evidence item marked {@code in_reply_to} the request, or a later message from the
 * addressee back to the requester. HIGH.
 */
@Component
public final class UnansweredRequestRule implements GapRule {

    @Override
    public FindingType type() {
        return FindingType.UNANSWERED_REQUEST;
    }

    @Override
    public List<Finding> evaluate(CaseContext ctx) {
        List<Finding> out = new ArrayList<>();
        for (Fact request : ctx.facts(FactType.REQUEST)) {
            EvidenceItem req = ctx.evidenceById(request.evidenceId());
            if (req == null || req.date() == null || hasReply(ctx, req)) {
                continue;
            }
            int days = BusinessDays.between(req.date(), ctx.referenceDate());
            if (days <= ctx.props().unansweredBusinessDays()) {
                continue;
            }
            out.add(new Finding(findingId(ctx, req.id()), ctx.caseId(), type(), req.toRole().name(), Severity.HIGH,
                    "Request to " + req.toRole().label() + " unanswered for " + days + " business days",
                    req.fromRole().label() + " asked on " + req.date() + ": \"" + request.quote() + "\" — no reply recorded as of "
                            + ctx.referenceDate() + " (threshold " + ctx.props().unansweredBusinessDays() + " business days).",
                    List.of(req.id())));
        }
        return out;
    }

    static boolean hasReply(CaseContext ctx, EvidenceItem req) {
        return ctx.evidence().stream().anyMatch(e ->
                req.id().equals(e.inReplyTo())
                        || (e.date() != null && e.date().isAfter(req.date()) && e.fromRole() == req.toRole() && e.toRole() == req.fromRole()));
    }
}
