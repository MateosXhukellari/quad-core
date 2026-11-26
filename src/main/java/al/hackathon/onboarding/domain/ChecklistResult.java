package al.hackathon.onboarding.domain;

import java.util.List;

public record ChecklistResult(String itemId, String label, ChecklistStatus status, String note, List<String> evidenceIds) {
}
