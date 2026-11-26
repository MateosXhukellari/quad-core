package al.hackathon.onboarding.rules;

import al.hackathon.onboarding.domain.Finding;
import java.util.List;

/**
 * Agent 3 — Gap Detector (deterministic). Finds what is wrong or missing for one employee.
 * Every {@link Finding} must cite at least one evidence id (the tracker row counts).
 */
public interface GapDetector {

    /** @return findings sorted by severity (HIGH first) */
    List<Finding> detect(CaseContext ctx);
}
