package al.hackathon.onboarding.inputs;

import al.hackathon.onboarding.domain.Confidence;
import al.hackathon.onboarding.domain.EmployeeCase;
import al.hackathon.onboarding.domain.FactType;
import al.hackathon.onboarding.domain.MovementType;
import al.hackathon.onboarding.domain.ReadinessLevel;
import al.hackathon.onboarding.domain.SourceRole;
import al.hackathon.onboarding.security.Role;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The stakeholder inputs of #60: which role may send each type, how its payload is validated, the evidence sentence it
 * becomes, and the one structured fact it yields. Deterministic (no LLM), so OFFLINE mode works the same.
 */
public enum RoleInputType {

    ACCESS_CONFIRMED(Role.EMPLOYEE, SourceRole.EMPLOYEE) {
        @Override
        void validate(Map<String, Object> p) {
            text(p, "system", 80);
        }

        @Override
        String sentence(EmployeeCase c, String author, Map<String, Object> p) {
            return c.name() + " confirmed that " + p.get("system") + " works for them.";
        }

        @Override
        Optional<FactSpec> fact(Map<String, Object> p) {
            // A self-report: lowest authority; AccessLedger only lets it complete access once an official source has
            // reached PROVISIONED (assumption A5).
            return Optional.of(new FactSpec(FactType.ACCESS_STATE, (String) p.get("system"), "USABLE", Confidence.MEDIUM));
        }
    },
    QUESTION(Role.EMPLOYEE, SourceRole.EMPLOYEE) {
        @Override
        void validate(Map<String, Object> p) {
            text(p, "text", 500);
        }

        @Override
        String sentence(EmployeeCase c, String author, Map<String, Object> p) {
            return c.name() + " asked: " + p.get("text");
        }

        @Override
        Optional<FactSpec> fact(Map<String, Object> p) {
            return Optional.of(new FactSpec(FactType.MISSING_INFO, "Employee question", (String) p.get("text"), Confidence.HIGH));
        }
    },
    BLOCKER_RESOLVED(Role.LINE_MANAGER, SourceRole.LINE_MANAGER) {
        @Override
        void validate(Map<String, Object> p) {
            text(p, "findingId", 120);
        }

        @Override
        String sentence(EmployeeCase c, String author, Map<String, Object> p) {
            return "Line Manager " + author + " reported blocker " + p.get("findingId") + " for " + c.name() + " as resolved.";
        }

        @Override
        Optional<FactSpec> fact(Map<String, Object> p) {
            return Optional.of(new FactSpec(FactType.BLOCKER, (String) p.get("findingId"), "RESOLVED", Confidence.HIGH));
        }
    },
    ROLE_CONFIRMED(Role.LINE_MANAGER, SourceRole.LINE_MANAGER) {
        @Override
        void validate(Map<String, Object> p) {
            text(p, "project", 80);
            text(p, "role", 80);
        }

        @Override
        String sentence(EmployeeCase c, String author, Map<String, Object> p) {
            return "Line Manager " + author + " confirmed " + c.name() + " as " + p.get("role") + " on project " + p.get("project") + ".";
        }
    },
    READINESS_VALIDATED(Role.TECHNICAL_LEAD, SourceRole.TECHNICAL_LEAD) {
        @Override
        void validate(Map<String, Object> p) {
            String level = text(p, "level", 40);
            if (ReadinessLevel.parse(level).filter(l -> l != ReadinessLevel.CANNOT_ASSESS).isEmpty()) {
                throw new InvalidInputException("payload.level must be a readiness level id, e.g. FINAL_READY");
            }
            p.put("level", ReadinessLevel.parse(level).orElseThrow().name());
        }

        @Override
        String sentence(EmployeeCase c, String author, Map<String, Object> p) {
            return "Technical Lead " + author + " validated " + c.name() + " as " + p.get("level") + " based on observed execution.";
        }

        @Override
        Optional<FactSpec> fact(Map<String, Object> p) {
            return Optional.of(new FactSpec(FactType.READINESS_CLAIM, "Technical readiness", (String) p.get("level"), Confidence.HIGH));
        }
    },
    KT_PLAN(Role.TECHNICAL_LEAD, SourceRole.TECHNICAL_LEAD) {
        @Override
        void validate(Map<String, Object> p) {
            if (!(p.get("topics") instanceof List<?> topics) || topics.isEmpty() || topics.size() > 30
                    || topics.stream().anyMatch(t -> !(t instanceof String s) || s.isBlank() || s.length() > 120)) {
                throw new InvalidInputException("payload.topics must be a non-empty list of up to 30 short texts");
            }
        }

        @Override
        String sentence(EmployeeCase c, String author, Map<String, Object> p) {
            return "Technical Lead " + author + " agreed a KT plan for " + c.name() + ": " + String.join("; ", strings(p.get("topics"))) + ".";
        }
    },
    START_CONFIRMED(Role.HR, SourceRole.HR) {
        @Override
        void validate(Map<String, Object> p) {
            try {
                LocalDate.parse(text(p, "startDate", 10));
            } catch (DateTimeParseException e) {
                throw new InvalidInputException("payload.startDate must be yyyy-MM-dd");
            }
            if (MovementType.parse(text(p, "movement", 20)) == MovementType.UNKNOWN) {
                throw new InvalidInputException("payload.movement must be \"New Hire\" or \"Reallocation\"");
            }
        }

        @Override
        String sentence(EmployeeCase c, String author, Map<String, Object> p) {
            return "HR confirmed the start of " + c.name() + " on " + p.get("startDate") + " as " + p.get("movement") + ".";
        }
    },
    INFO_MISSING(Role.HR, SourceRole.HR) {
        @Override
        void validate(Map<String, Object> p) {
            text(p, "field", 80);
        }

        @Override
        String sentence(EmployeeCase c, String author, Map<String, Object> p) {
            return "HR reported that the " + p.get("field") + " of " + c.name() + " is missing.";
        }

        @Override
        Optional<FactSpec> fact(Map<String, Object> p) {
            return Optional.of(new FactSpec(FactType.MISSING_INFO, (String) p.get("field"), "Reported missing by HR", Confidence.HIGH));
        }
    };

    /** The structured fact an input yields; the quote is always the input's evidence sentence. */
    record FactSpec(FactType type, String subject, String value, Confidence confidence) {
    }

    private final Role role;
    private final SourceRole sourceRole;

    RoleInputType(Role role, SourceRole sourceRole) {
        this.role = role;
        this.sourceRole = sourceRole;
    }

    public Role role() {
        return role;
    }

    public SourceRole sourceRole() {
        return sourceRole;
    }

    /** Checks and normalises the payload in place. @throws InvalidInputException when invalid */
    abstract void validate(Map<String, Object> payload);

    /** The evidence body's first sentence (cited as the fact's quote). */
    abstract String sentence(EmployeeCase c, String authorName, Map<String, Object> payload);

    Optional<FactSpec> fact(Map<String, Object> payload) {
        return Optional.empty();
    }

    public static RoleInputType parse(String raw) {
        try {
            return valueOf(raw == null ? "" : raw.trim());
        } catch (IllegalArgumentException e) {
            throw new InvalidInputException("Unknown input type '" + raw + "'");
        }
    }

    static String text(Map<String, Object> p, String key, int max) {
        if (!(p.get(key) instanceof String s) || s.isBlank()) {
            throw new InvalidInputException("payload." + key + " is required");
        }
        String v = s.trim().replaceAll("\\s+", " ");
        if (v.length() > max) {
            throw new InvalidInputException("payload." + key + " is longer than " + max + " characters");
        }
        p.put(key, v);
        return v;
    }

    @SuppressWarnings("unchecked")
    static List<String> strings(Object o) {
        return ((List<Object>) o).stream().map(x -> x.toString().trim()).toList();
    }
}
