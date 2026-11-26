package al.hackathon.onboarding.planning;

import al.hackathon.onboarding.domain.Conflict;
import al.hackathon.onboarding.domain.Finding;
import al.hackathon.onboarding.domain.NextAction;
import al.hackathon.onboarding.rules.CaseContext;
import java.util.List;

/**
 * Agent 6 — Next-Action Planner. One action per open finding / conflict, owner from the owner-mapping table
 * ({@code data/config/owner-mapping.json}); never invents people; drafts are never sent automatically.
 */
public interface NextActionPlanner {

    List<NextAction> plan(CaseContext ctx, List<Finding> findings, List<Conflict> conflicts);
}
