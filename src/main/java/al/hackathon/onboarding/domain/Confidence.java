package al.hackathon.onboarding.domain;

public enum Confidence {
    LOW, MEDIUM, HIGH;

    public Confidence lower() {
        return this == HIGH ? MEDIUM : LOW;
    }
}
