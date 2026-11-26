package al.hackathon.onboarding.followup;

import al.hackathon.onboarding.domain.SourceRole;
import al.hackathon.onboarding.security.CurrentUser;
import al.hackathon.onboarding.security.Role;
import java.util.Optional;

/** #97: which login role acts for a follow-up's owner role. Roles without a login are closed by the PMO on their behalf. */
final class OwnerRoles {

    private OwnerRoles() {
    }

    static Optional<Role> loginRole(SourceRole owner) {
        return Optional.ofNullable(switch (owner) {
            case TECHNICAL_LEAD -> Role.TECH_LEAD;
            case LINE_MANAGER -> Role.LINE_MANAGER;
            case HR -> Role.HR;
            case EMPLOYEE -> Role.EMPLOYEE;
            case PMO_COORDINATOR, PMO_TRACKER -> Role.PMO_COORDINATOR;
            default -> null;
        });
    }

    /** {@code OWNER} or {@code PMO_ON_BEHALF}. */
    static String closableBy(SourceRole owner) {
        return loginRole(owner).isPresent() ? "OWNER" : "PMO_ON_BEHALF";
    }

    /** May this user acknowledge or complete it: the owner's login role, or the PMO for an owner without a login. */
    static boolean mayAct(CurrentUser.AppUser u, SourceRole owner) {
        return loginRole(owner).map(u::has).orElseGet(() -> u.has(Role.PMO_COORDINATOR));
    }

    /** Is it in this user's list: PMO and Management see all; others only follow-ups their role owns. */
    static boolean mayList(CurrentUser.AppUser u, FollowUpEntity f) {
        if (!u.canSee(f.getCaseId())) {
            return false;
        }
        if (u.has(Role.PMO_COORDINATOR) || u.has(Role.MANAGEMENT)) {
            return true;
        }
        return loginRole(f.getOwnerRole()).map(u::has).orElse(false);
    }
}
