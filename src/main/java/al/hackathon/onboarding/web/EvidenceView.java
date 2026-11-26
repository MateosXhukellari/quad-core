package al.hackathon.onboarding.web;

import al.hackathon.onboarding.domain.EvidenceItem;
import al.hackathon.onboarding.domain.EvidenceType;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * One evidence item for the side panel, with the body split around the cited quote so the UI can highlight it
 * without parsing or injecting HTML.
 *
 * @param found false when no quote was given or the quote does not occur in the body ({@code before} is then the whole body)
 */
public record EvidenceView(
        String id,
        EvidenceType type,
        LocalDate date,
        String source,
        String title,
        String inReplyTo,
        String quote,
        boolean found,
        String before,
        String match,
        String after) {

    public static EvidenceView of(EvidenceItem e, String quote) {
        String body = e.body() == null ? "" : e.body();
        String q = quote == null ? "" : quote.strip();
        int[] at = q.isEmpty() ? null : locate(body, q);
        if (at == null) {
            return new EvidenceView(e.id(), e.type(), e.date(), e.sourceLabel(), e.title(), e.inReplyTo(),
                    q.isEmpty() ? null : q, false, body, "", "");
        }
        return new EvidenceView(e.id(), e.type(), e.date(), e.sourceLabel(), e.title(), e.inReplyTo(), q, true,
                body.substring(0, at[0]), body.substring(at[0], at[1]), body.substring(at[1]));
    }

    /**
     * Where {@code quote} occurs in {@code body}, as [start, end) offsets into the original body; null if absent.
     * Uses FactValidator's normalisation (typographic quotes, whitespace runs), so every quote the validator accepted is
     * found; then retries ignoring case. Offsets are mapped back char by char, so the highlight never drifts.
     */
    static int[] locate(String body, String quote) {
        for (boolean ignoreCase : new boolean[] {false, true}) {
            List<Integer> offsets = new ArrayList<>();
            String b = normalise(body, ignoreCase, offsets);
            String q = normalise(quote, ignoreCase, null);
            int i = q.isEmpty() ? -1 : b.indexOf(q);
            if (i >= 0) {
                return new int[] {offsets.get(i), offsets.get(i + q.length() - 1) + 1};
            }
        }
        return null;
    }

    /** Same rules as FactValidator.normalise; {@code offsets} (if given) receives each output char's index in {@code s}. */
    private static String normalise(String s, boolean ignoreCase, List<Integer> offsets) {
        StringBuilder out = new StringBuilder(s.length());
        int space = -1; // start of a pending whitespace run
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (" \t\n\u000B\f\r".indexOf(c) >= 0) { // the chars regex \\s matches
                if (space < 0) space = i;
                continue;
            }
            if (space >= 0 && !out.isEmpty()) {
                out.append(' ');
                if (offsets != null) offsets.add(space);
            }
            space = -1;
            c = switch (c) {
                case '\u2018', '\u2019' -> '\'';
                case '\u201C', '\u201D' -> '"';
                default -> c;
            };
            out.append(ignoreCase ? Character.toLowerCase(c) : c); // char-to-char, so offsets stay aligned
            if (offsets != null) offsets.add(i);
        }
        return out.toString();
    }
}
