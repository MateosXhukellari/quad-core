package al.hackathon.onboarding.web;

import al.hackathon.onboarding.domain.EvidenceItem;
import al.hackathon.onboarding.domain.EvidenceType;
import java.time.LocalDate;
import java.util.Locale;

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
        int at = -1;
        String q = quote == null ? "" : quote.strip();
        if (!q.isEmpty()) {
            at = body.indexOf(q);
            if (at < 0) {
                at = body.toLowerCase(Locale.ROOT).indexOf(q.toLowerCase(Locale.ROOT));
            }
        }
        if (at < 0) {
            return new EvidenceView(e.id(), e.type(), e.date(), e.sourceLabel(), e.title(), e.inReplyTo(),
                    q.isEmpty() ? null : q, false, body, "", "");
        }
        return new EvidenceView(e.id(), e.type(), e.date(), e.sourceLabel(), e.title(), e.inReplyTo(), q, true,
                body.substring(0, at), body.substring(at, at + q.length()), body.substring(at + q.length()));
    }
}
