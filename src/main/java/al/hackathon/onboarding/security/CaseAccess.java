package al.hackathon.onboarding.security;

import al.hackathon.onboarding.domain.EmployeeCase;
import al.hackathon.onboarding.ingestion.IngestionAgent;
import java.util.Arrays;
import java.util.Locale;
import java.util.NoSuchElementException;
import org.springframework.stereotype.Component;

/**
 * The one visibility rule (#59), used by every endpoint and the live-event stream (#61):
 * EMPLOYEE sees only their own case, LINE_MANAGER the cases whose tracker manager is them, every other role all cases.
 * A user with several roles gets the union. The server decides, so the frontend can never leak another case.
 */
@Component
public class CaseAccess {

    private final IngestionAgent ingestion;

    public CaseAccess(IngestionAgent ingestion) {
        this.ingestion = ingestion;
    }

    public boolean canSee(CurrentUser user, EmployeeCase c) {
        if (user.roles().stream().anyMatch(Role::seesAllCases)) {
            return true;
        }
        if (user.has(Role.EMPLOYEE) && user.caseId() != null && user.caseId().equalsIgnoreCase(c.caseId())) {
            return true;
        }
        return user.has(Role.LINE_MANAGER) && user.managerName() != null && c.manager() != null
                && norm(user.managerName()).equals(norm(c.manager()));
    }

    public boolean canSee(CurrentUser user, String caseId) {
        return caseId != null && ingestion.findCase(caseId).map(c -> canSee(user, c)).orElse(false);
    }

    /** @throws NoSuchElementException unknown case (404) · @throws ForbiddenException not visible (403) */
    public EmployeeCase requireCase(CurrentUser user, String caseId) {
        EmployeeCase c = ingestion.findCase(caseId).orElseThrow(() -> new NoSuchElementException("Unknown case " + caseId));
        if (!canSee(user, c)) {
            throw new ForbiddenException("You may not see case " + caseId);
        }
        return c;
    }

    /** 403 for a known case the user may not see; an unknown id passes (callers return nothing for it). */
    public void denyIfNotVisible(CurrentUser user, String caseId) {
        ingestion.findCase(caseId).filter(c -> !canSee(user, c)).ifPresent(c -> {
            throw new ForbiddenException("You may not see case " + caseId);
        });
    }

    /** @throws ForbiddenException when the user has none of the roles */
    public void requireRole(CurrentUser user, Role... roles) {
        if (!user.hasAny(roles)) {
            throw new ForbiddenException("Requires role " + String.join(" or ", Arrays.stream(roles).map(Role::name).toList()));
        }
    }

    private static String norm(String s) {
        return s.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }
}
