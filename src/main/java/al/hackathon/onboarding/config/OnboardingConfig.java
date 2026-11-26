package al.hackathon.onboarding.config;

import al.hackathon.onboarding.domain.SourceRole;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Business configuration encoded from the Starter Pack (sections 6-8) plus the copilot's own decision tables.
 * Loaded from {@code src/main/resources/data/config/*.json} so it can be reviewed and changed without code.
 */
@Component
public class OnboardingConfig {

    public static final String TECHNICAL_READINESS = "TECHNICAL_READINESS";
    public static final String ACCESS_STATE = "ACCESS_STATE";

    public record ChecklistItem(String id, String label) {
    }

    record ChecklistFile(List<ChecklistItem> items) {
    }

    record AuthorityFile(Map<String, Map<String, Integer>> domains, List<String> technicalOwnerRoles) {
    }

    public record OwnerMapping(String finding, String ownerRole, String approver, String why) {
    }

    record OwnerFile(List<OwnerMapping> mappings, Map<String, String> roleLabels) {
    }

    private final List<ChecklistItem> checklist;
    private final AuthorityFile authority;
    private final OwnerFile owners;

    public OnboardingConfig() {
        this.checklist = List.copyOf(Json.readClasspath("data/config/checklist.json", ChecklistFile.class).items());
        this.authority = Json.readClasspath("data/config/source-authority.json", AuthorityFile.class);
        this.owners = Json.readClasspath("data/config/owner-mapping.json", OwnerFile.class);
        if (checklist.size() != 11) {
            throw new IllegalStateException("Checklist must have the 11 items from the brief, found " + checklist.size());
        }
    }

    public List<ChecklistItem> checklist() {
        return checklist;
    }

    /** Authority weight of a source for a domain (TECHNICAL_READINESS or ACCESS_STATE). Unknown = 0. */
    public int weight(String domain, SourceRole role) {
        return authority.domains().getOrDefault(domain, Map.of()).getOrDefault(role.name(), 0);
    }

    public Map<String, Integer> authorityTable(String domain) {
        return authority.domains().getOrDefault(domain, Map.of());
    }

    public Set<SourceRole> technicalOwnerRoles() {
        return authority.technicalOwnerRoles().stream().map(SourceRole::parse).collect(Collectors.toUnmodifiableSet());
    }

    public boolean isTechnicalOwner(SourceRole role) {
        return technicalOwnerRoles().contains(role);
    }

    /** Owner mapping for a finding key such as {@code ACCESS_INCOMPLETE:AWAITING_APPROVAL}; falls back to the bare type. */
    public OwnerMapping ownerFor(String findingKey) {
        Optional<OwnerMapping> exact = owners.mappings().stream().filter(m -> m.finding().equals(findingKey)).findFirst();
        if (exact.isPresent()) {
            return exact.get();
        }
        String type = findingKey.contains(":") ? findingKey.substring(0, findingKey.indexOf(':')) : findingKey;
        return owners.mappings().stream()
                .filter(m -> m.finding().equals(type) || m.finding().startsWith(type + ":"))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No owner mapping for " + findingKey));
    }

    public List<OwnerMapping> ownerMappings() {
        return owners.mappings();
    }

    public String roleLabel(SourceRole role) {
        return owners.roleLabels().getOrDefault(role.name(), role.label());
    }
}
