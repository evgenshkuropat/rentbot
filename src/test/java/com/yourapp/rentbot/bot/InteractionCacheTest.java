package com.yourapp.rentbot.bot;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

class InteractionCacheTest {
    private final AtomicLong now = new AtomicLong();
    private final InteractionCache<String> cache = new InteractionCache<>(Duration.ofNanos(10), now::get);

    @Test
    void pagingCannotExtendOrRestoreExpiredSearch() {
        cache.put(1, "first");
        now.set(9);
        cache.replaceIfCurrent(1, "first", "second");
        assertThat(cache.get(1)).isEqualTo("second");
        now.set(10);
        cache.replaceIfCurrent(1, "second", "third");
        assertThat(cache.get(1)).isNull();
        cache.put(1, "fresh");
        cache.replaceIfCurrent(1, "second", "stale");
        assertThat(cache.get(1)).isEqualTo("fresh");
    }

    @Test
    void expiredEditIsNeverConsumedEvenBeforeScheduledCleanup() {
        cache.put(1, "LAYOUT");
        cache.put(2, "DISTRICT");
        now.set(9);
        assertThat(cache.remove(1)).isEqualTo("LAYOUT");
        assertThat(cache.remove(1)).isNull();
        now.set(10);
        assertThat(cache.remove(2)).isNull();
    }

    @Test
    void cleanupAndConcurrentWritesKeepOnlyCurrentUsers() throws Exception {
        for (int i = 0; i < 10_000; i++) cache.put(i, "old");
        now.set(10);
        try (var pool = Executors.newFixedThreadPool(3)) {
            var cleanup = pool.submit(cache::cleanup);
            var even = pool.submit(() -> {
                for (int i = 0; i < 10_000; i += 2) cache.put(i, "fresh");
            });
            var odd = pool.submit(() -> {
                for (int i = 1; i < 10_000; i += 2) cache.put(i, "fresh");
            });
            cleanup.get();
            even.get();
            odd.get();
        }
        assertThat(cache.snapshot()).hasSize(10_000).containsOnly("fresh");
        now.set(20);
        assertThat(cache.snapshot()).isEmpty();
    }
}
