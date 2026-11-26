package al.hackathon.onboarding.security;

import java.util.Locale;

/** {@code app.security.mode}: {@code off} (default, no Keycloak, dev headers) or {@code keycloak} (JWT required). */
public enum SecurityMode {
    OFF, KEYCLOAK;

    public static SecurityMode parse(String raw) {
        return raw != null && raw.trim().toLowerCase(Locale.ROOT).equals("keycloak") ? KEYCLOAK : OFF;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
