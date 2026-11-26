package al.hackathon.onboarding.rules;

import java.time.DayOfWeek;
import java.time.LocalDate;

/** Business-day arithmetic (Mon–Fri; public holidays are out of scope — assumption A7). */
public final class BusinessDays {

    private BusinessDays() {
    }

    /** Business days strictly after {@code from} up to and including {@code to}. */
    public static int between(LocalDate from, LocalDate to) {
        int count = 0;
        for (LocalDate d = from.plusDays(1); !d.isAfter(to); d = d.plusDays(1)) {
            if (isBusinessDay(d)) {
                count++;
            }
        }
        return count;
    }

    public static LocalDate plus(LocalDate from, int businessDays) {
        LocalDate d = from;
        int added = 0;
        while (added < businessDays) {
            d = d.plusDays(1);
            if (isBusinessDay(d)) {
                added++;
            }
        }
        return d;
    }

    static boolean isBusinessDay(LocalDate d) {
        return d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY;
    }
}
