package al.hackathon.onboarding.config;

import java.time.LocalDate;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Application settings.
 *
 * @param referenceDate          the "as-of" date; defaults to 2026-10-14, the last date in the evidence
 * @param staleDays              a tracker row older than this (in calendar days) is stale
 * @param unansweredBusinessDays a request with no reply after this many business days is unanswered
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        @DefaultValue("2026-10-14") LocalDate referenceDate,
        @DefaultValue("7") int staleDays,
        @DefaultValue("3") int unansweredBusinessDays,
        @DefaultValue Ai ai) {

    /**
     * @param mode  auto (online if ANTHROPIC_API_KEY is set) | offline | online
     * @param model Anthropic model id
     */
    public record Ai(@DefaultValue("auto") String mode, @DefaultValue("claude-sonnet-5-5") String model) {
    }

    public static AppProperties defaults() {
        return new AppProperties(LocalDate.of(2026, 10, 14), 7, 3, new Ai("offline", "claude-sonnet-5-5"));
    }
}
