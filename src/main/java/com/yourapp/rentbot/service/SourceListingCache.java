package com.yourapp.rentbot.service;

import com.yourapp.rentbot.service.dto.ListingDto;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/** Shared by manual and scheduled searches. Each source/region has one refresh at a time. */
final class SourceListingCache {
    interface Loader { List<ListingDto> load() throws IOException; }
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(SourceListingCache.class);
    private static final long TTL = 600_000, FAILURE_TTL = 120_000, MAX_STALE = 1_800_000;
    private final ConcurrentHashMap<String, Slot> slots = new ConcurrentHashMap<>();
    // A source-level pause or exhausted cycle budget already controls the next attempt.
    static class Deferred extends IOException {
        Deferred(String message) { super(message); }
    }

    static final class Partial extends IOException {
        final List<ListingDto> rows;
        Partial(List<ListingDto> rows, IOException cause) {
            super(cause);
            this.rows = List.copyOf(rows);
        }
    }

    private final long maxStale;
    private final LongSupplier clock;
    SourceListingCache() { this(System::currentTimeMillis); }
    SourceListingCache(LongSupplier clock) { this(clock, MAX_STALE); }
    SourceListingCache(LongSupplier clock, long maxStale) {
        this.clock = clock;
        this.maxStale = maxStale;
    }

    List<ListingDto> get(String key, Loader loader) throws IOException {
        Slot slot = slots.computeIfAbsent(key, ignored -> new Slot());
        synchronized (slot) {
            long now = clock.getAsLong();
            if (now < slot.refreshAt) {
                log.debug("Source cache hit key={} count={}", key, slot.rows.size());
                return now - slot.loadedAt < maxStale ? slot.rows : List.of();
            }
            try {
                List<ListingDto> rows = List.copyOf(loader.load());
                slot.rows = rows;
                slot.loadedAt = clock.getAsLong();
                slot.refreshAt = slot.loadedAt + TTL;
                log.info("Source cache refreshed key={} count={} ttlSeconds={}", key, rows.size(), TTL / 1000);
                return rows;
            } catch (IOException | RuntimeException e) {
                long failedAt = clock.getAsLong();
                boolean deferred = e instanceof Deferred || (e instanceof Partial && e.getCause() instanceof Deferred);
                slot.refreshAt = failedAt + (deferred ? 0 : FAILURE_TTL);
                if (e instanceof Partial partial && !partial.rows.isEmpty()) {
                    slot.rows = partial.rows;
                    slot.loadedAt = failedAt;
                    log.warn("Source cache partial key={} count={} reason={}", key, slot.rows.size(), partial.getCause().getMessage());
                } else if (!deferred) {
                    log.warn("Source cache refresh failed key={} errorType={} retrySeconds={}", key, e.getClass().getSimpleName(), FAILURE_TTL / 1000);
                }
                if (slot.loadedAt >= 0 && failedAt - slot.loadedAt < maxStale) return slot.rows;
                throw e;
            }
        }
    }
    private static class Slot {
        List<ListingDto> rows = List.of();
        long loadedAt = -MAX_STALE, refreshAt;
    }
}
