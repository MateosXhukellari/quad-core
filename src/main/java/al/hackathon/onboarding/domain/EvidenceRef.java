package al.hackathon.onboarding.domain;

/** A citation: which evidence item, which verbatim quote, said by whom. */
public record EvidenceRef(String evidenceId, String quote, String source) {

    public static EvidenceRef of(Fact f) {
        return new EvidenceRef(f.evidenceId(), f.quote(), f.sourceRole().label() + " · " + f.date());
    }
}
