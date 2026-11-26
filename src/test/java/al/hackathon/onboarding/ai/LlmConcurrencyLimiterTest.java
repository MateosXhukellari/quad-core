package al.hackathon.onboarding.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** #31: a LIVE warm-up fires ~30 LLM calls at once; at most {@code max-concurrent-calls} may reach the provider. */
class LlmConcurrencyLimiterTest {

    @Test
    void thirtyParallelCallsNeverExceedTheCap() throws Exception {
        LlmConcurrencyLimiter limiter = new LlmConcurrencyLimiter(3);
        AtomicInteger inside = new AtomicInteger();
        AtomicInteger maxSeen = new AtomicInteger();
        List<Future<Integer>> results = new ArrayList<>();
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 30; i++) {
                int n = i;
                results.add(pool.submit(() -> limiter.call(() -> {
                    maxSeen.accumulateAndGet(inside.incrementAndGet(), Math::max);
                    try {
                        Thread.sleep(20);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    inside.decrementAndGet();
                    return n;
                }).value()));
            }
        }
        List<Integer> values = new ArrayList<>();
        for (Future<Integer> f : results) {
            values.add(f.get());
        }
        assertThat(values).hasSize(30).doesNotHaveDuplicates();
        assertThat(maxSeen.get()).isEqualTo(3);
        assertThat(limiter.peakConcurrent()).isEqualTo(3);
    }

    @Test
    void slotIsReleasedWhenTheCallFails() {
        LlmConcurrencyLimiter limiter = new LlmConcurrencyLimiter(1);
        assertThatThrownBy(() -> limiter.call(() -> {
            throw new IllegalStateException("provider down");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(limiter.call(() -> "next call still gets a slot").value()).isNotNull();
    }

    @Test
    void capMustBePositive() {
        assertThatThrownBy(() -> new LlmConcurrencyLimiter(0)).isInstanceOf(IllegalArgumentException.class);
    }
}
