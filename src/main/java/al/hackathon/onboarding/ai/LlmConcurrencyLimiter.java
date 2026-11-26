package al.hackathon.onboarding.ai;

import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Caps how many LLM calls run at the same time (#31). The pipeline warm-up analyses all 10 cases in parallel on
 * virtual threads, which in LIVE mode would fire ~30 provider calls at once and risk HTTP 429. Calls beyond the cap
 * wait in FIFO order; the wait is reported so the AI trace can show it.
 */
@Component
public class LlmConcurrencyLimiter {

    /** Result of a limited call: the value plus how long it waited for a slot. */
    public record Limited<T>(T value, long queuedMs) {
    }

    private final int maxConcurrent;
    private final Semaphore slots;
    private final AtomicInteger inFlight = new AtomicInteger();
    private final AtomicInteger peak = new AtomicInteger();

    public LlmConcurrencyLimiter(@Value("${app.ai.max-concurrent-calls:3}") int maxConcurrent) {
        if (maxConcurrent < 1) {
            throw new IllegalArgumentException("app.ai.max-concurrent-calls must be >= 1");
        }
        this.maxConcurrent = maxConcurrent;
        this.slots = new Semaphore(maxConcurrent, true);
    }

    public <T> Limited<T> call(Supplier<T> work) {
        long start = System.nanoTime();
        slots.acquireUninterruptibly();
        long queuedMs = (System.nanoTime() - start) / 1_000_000;
        peak.accumulateAndGet(inFlight.incrementAndGet(), Math::max);
        try {
            return new Limited<>(work.get(), queuedMs);
        } finally {
            inFlight.decrementAndGet();
            slots.release();
        }
    }

    public int maxConcurrent() {
        return maxConcurrent;
    }

    /** Highest number of calls observed in flight at once since start-up. */
    public int peakConcurrent() {
        return peak.get();
    }
}
