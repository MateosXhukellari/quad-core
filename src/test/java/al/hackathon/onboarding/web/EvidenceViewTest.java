package al.hackathon.onboarding.web;

import static org.assertj.core.api.Assertions.assertThat;

import al.hackathon.onboarding.domain.EvidenceItem;
import al.hackathon.onboarding.domain.EvidenceType;
import al.hackathon.onboarding.domain.SourceRole;
import al.hackathon.onboarding.extraction.FactValidator;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** The side panel must find every quote the FactValidator accepted, and highlight exactly the original text. */
class EvidenceViewTest {

    private static EvidenceView view(String body, String quote) {
        var e = new EvidenceItem("EV-99", EvidenceType.EMAIL, LocalDate.of(2026, 10, 14), SourceRole.ACCESS_SUPPORT,
                SourceRole.UNKNOWN, "ONB-002", null, null, "t", body);
        return EvidenceView.of(e, quote);
    }

    @Test
    void findsQuotesAcrossLineBreaksAndTypographicQuotes() {
        String body = "Hi team,\n\nLeo’s Orion Portal is   still\nawaiting approval. Thanks";
        String quote = "Leo's Orion Portal is still awaiting approval.";
        assertThat(FactValidator.isVerbatim(quote, body)).isTrue();
        EvidenceView v = view(body, quote);
        assertThat(v.found()).isTrue();
        assertThat(v.match()).isEqualTo("Leo’s Orion Portal is   still\nawaiting approval.");
        assertThat(v.before() + v.match() + v.after()).isEqualTo(body);
    }

    @Test
    void caseInsensitiveMatchKeepsOffsetsWhenLowercasingChangesLength() {
        // "İ".toLowerCase() is two chars; a lowercased-string index would shift the highlight.
        String body = "İİİ Nova VPN is active.";
        EvidenceView v = view(body, "nova vpn IS ACTIVE.");
        assertThat(v.found()).isTrue();
        assertThat(v.match()).isEqualTo("Nova VPN is active.");
        assertThat(v.before()).isEqualTo("İİİ ");
    }

    @Test
    void absentQuoteShowsTheWholeBody() {
        EvidenceView v = view("Nova VPN is active.", "not here");
        assertThat(v.found()).isFalse();
        assertThat(v.before()).isEqualTo("Nova VPN is active.");
    }
}
