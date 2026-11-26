package al.hackathon.onboarding.ingestion;

import al.hackathon.onboarding.config.Json;
import al.hackathon.onboarding.domain.EmployeeCase;
import al.hackathon.onboarding.domain.EvidenceItem;
import al.hackathon.onboarding.domain.EvidenceType;
import al.hackathon.onboarding.domain.MovementType;
import al.hackathon.onboarding.domain.SourceRole;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

/** Loads {@code data/employees.json} and {@code data/evidence/*.md} from the classpath once at start-up. */
@Component
public class FileIngestionAgent implements IngestionAgent {

    private static final Logger log = LoggerFactory.getLogger(FileIngestionAgent.class);
    private static final Set<String> MISSING_MARKERS = Set.of("", "-", "—", "–", "n/a", "null", "tbd");

    record TrackerRow(String caseId, String employee, String startDate, String movement, String project,
                      String manager, String status, String lastUpdate) {
    }

    record TrackerFile(List<TrackerRow> cases) {
    }

    private final Map<String, EmployeeCase> cases = new LinkedHashMap<>();
    private final List<EvidenceItem> evidence = new ArrayList<>();
    private final List<String> problems = new ArrayList<>();

    public FileIngestionAgent() {
        this("data/employees.json", "classpath:data/evidence/*.md");
    }

    public FileIngestionAgent(String trackerPath, String evidencePattern) {
        int n = 0;
        for (TrackerRow row : Json.readClasspath(trackerPath, TrackerFile.class).cases()) {
            n++;
            if (clean(row.caseId()) == null) {
                problems.add("Tracker row " + n + ": missing caseId — row skipped");
                continue;
            }
            EmployeeCase c = normalise(row, problems);
            if (cases.containsKey(c.caseId())) {
                problems.add(c.caseId() + ": duplicate tracker row — first one kept");
                continue;
            }
            cases.put(c.caseId(), c);
            evidence.add(trackerEvidence(c));
        }
        loadEvidence(evidencePattern);
        evidence.sort(Comparator.comparing(EvidenceItem::date, Comparator.nullsFirst(Comparator.naturalOrder()))
                .thenComparing(EvidenceItem::id));
        problems.forEach(p -> log.warn("Ingestion problem: {}", p));
        log.info("Ingested {} cases and {} evidence items (incl. tracker rows), {} problem(s)", cases.size(), evidence.size(), problems.size());
    }

    static EmployeeCase normalise(TrackerRow row, List<String> problems) {
        String id = row.caseId().trim();
        if (clean(row.employee()) == null) problems.add(id + ": employee name missing");
        if (MovementType.parse(row.movement()) == MovementType.UNKNOWN) problems.add(id + ": unknown movement type '" + row.movement() + "'");
        if (clean(row.status()) == null) problems.add(id + ": status missing");
        return new EmployeeCase(
                id,
                clean(row.employee()),
                date(row.startDate(), id + ": startDate", problems),
                MovementType.parse(row.movement()),
                clean(row.project()),
                clean(row.manager()),
                clean(row.status()),
                date(row.lastUpdate(), id + ": lastUpdate", problems));
    }

    /** ISO date or null; a bad value is reported, not thrown. */
    static LocalDate date(String raw, String where, List<String> problems) {
        if (raw == null || raw.isBlank()) {
            problems.add(where + " missing");
            return null;
        }
        try {
            return LocalDate.parse(raw.trim());
        } catch (java.time.format.DateTimeParseException e) {
            problems.add(where + " '" + raw + "' is not a yyyy-MM-dd date");
            return null;
        }
    }

    /** Trim and collapse whitespace; treat dashes / blanks as missing (null). */
    static String clean(String raw) {
        if (raw == null) {
            return null;
        }
        String v = raw.trim().replaceAll("\\s+", " ");
        return MISSING_MARKERS.contains(v.toLowerCase()) ? null : v;
    }

    /** The tracker row itself is evidence (source: PMO tracker) so tracker-based findings can be cited. */
    static EvidenceItem trackerEvidence(EmployeeCase c) {
        String body = "Case " + c.caseId()
                + " | Employee: " + c.name()
                + " | Start: " + c.startDate()
                + " | Movement: " + c.movement().label()
                + " | Project: " + (c.project() == null ? "(missing)" : c.project())
                + " | Manager: " + (c.manager() == null ? "(missing)" : c.manager())
                + " | Status: " + c.trackerStatus()
                + " | Last update: " + c.lastUpdate();
        return new EvidenceItem(c.trackerEvidenceId(), EvidenceType.TRACKER_ROW, c.lastUpdate(), SourceRole.PMO_TRACKER,
                SourceRole.UNKNOWN, c.caseId(), c.project(), null, "Tracker row " + c.caseId(), body);
    }

    private void loadEvidence(String pattern) {
        try {
            Resource[] resources = new PathMatchingResourcePatternResolver().getResources(pattern);
            Arrays.sort(resources, Comparator.comparing(Resource::getFilename));
            for (Resource r : resources) {
                FrontMatter fm;
                try {
                    fm = FrontMatter.parse(r.getContentAsString(StandardCharsets.UTF_8));
                } catch (IllegalArgumentException e) {
                    problems.add(r.getFilename() + ": " + e.getMessage() + " — file skipped");
                    continue;
                }
                String id = fm.get("id");
                if (id == null) {
                    problems.add(r.getFilename() + ": missing front-matter field 'id' — file skipped");
                    continue;
                }
                String caseId = fm.get("employee_case");
                if (caseId == null) {
                    problems.add(id + ": no employee_case — kept, but not linked to any case");
                } else if (!cases.containsKey(caseId)) {
                    problems.add(id + ": references unknown case " + caseId + " — kept, not linked");
                }
                EvidenceType type;
                try {
                    type = EvidenceType.valueOf(String.valueOf(fm.get("type")));
                } catch (IllegalArgumentException e) {
                    problems.add(id + ": unknown type '" + fm.get("type") + "' — treated as EMAIL");
                    type = EvidenceType.EMAIL;
                }
                evidence.add(new EvidenceItem(
                        id,
                        type,
                        date(fm.get("date"), id + ": date", problems),
                        SourceRole.parse(fm.get("from_role")),
                        SourceRole.parse(fm.get("to_role")),
                        caseId,
                        fm.get("project"),
                        fm.get("in_reply_to"),
                        fm.get("title"),
                        fm.body()));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }


    @Override
    public List<EmployeeCase> cases() {
        return List.copyOf(cases.values());
    }

    @Override
    public Optional<EmployeeCase> findCase(String caseId) {
        return Optional.ofNullable(cases.get(caseId));
    }

    @Override
    public List<EvidenceItem> evidenceFor(String caseId) {
        return evidence.stream().filter(e -> caseId.equals(e.employeeCase())).toList();
    }

    @Override
    public List<EvidenceItem> allEvidence() {
        return List.copyOf(evidence);
    }

    @Override
    public List<String> validationProblems() {
        return List.copyOf(problems);
    }
}
