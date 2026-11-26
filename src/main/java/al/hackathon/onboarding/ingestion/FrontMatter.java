package al.hackathon.onboarding.ingestion;

import java.util.LinkedHashMap;
import java.util.Map;

/** Minimal "---" front-matter parser for the evidence Markdown files (flat key: value pairs only). */
public record FrontMatter(Map<String, String> fields, String body) {

    public static FrontMatter parse(String text) {
        String normalised = text.replace("\r\n", "\n");
        if (!normalised.startsWith("---\n")) {
            return new FrontMatter(Map.of(), normalised.strip());
        }
        int end = normalised.indexOf("\n---", 4);
        if (end < 0) {
            throw new IllegalArgumentException("Unterminated front-matter");
        }
        Map<String, String> fields = new LinkedHashMap<>();
        for (String line : normalised.substring(4, end).split("\n")) {
            int colon = line.indexOf(':');
            if (colon > 0) {
                fields.put(line.substring(0, colon).trim(), line.substring(colon + 1).trim());
            }
        }
        String body = normalised.substring(end + 4).strip();
        return new FrontMatter(Map.copyOf(fields), body);
    }

    public String get(String key) {
        String v = fields.get(key);
        return v == null || v.isBlank() ? null : v;
    }
}
