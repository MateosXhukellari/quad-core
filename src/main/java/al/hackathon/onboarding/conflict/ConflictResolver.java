package al.hackathon.onboarding.conflict;

import al.hackathon.onboarding.domain.Conflict;
import al.hackathon.onboarding.rules.CaseContext;
import java.util.List;

/**
 * Agent 4 — Conflict Resolver. Detects contradictory claims about the same subject and resolves them with the
 * source-authority matrix ({@code data/config/source-authority.json}); newer evidence wins on equal authority;
 * otherwise {@code requiresHuman}. Rules decide — an LLM may only fill {@link Conflict#explanation()}.
 */
public interface ConflictResolver {

    List<Conflict> resolve(CaseContext ctx);
}
