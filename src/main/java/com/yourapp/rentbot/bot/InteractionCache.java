package com.yourapp.rentbot.bot;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

/** One transient value per user. Only cache operations hold the lock, never I/O. */
final class InteractionCache<T> {
    private record Entry<T>(T value, long writtenAt) {}

    private final Map<Long, Entry<T>> entries = new HashMap<>();
    private final long ttl;
    private final LongSupplier clock;

    InteractionCache(Duration lifetime) {
        this(lifetime, System::nanoTime);
    }

    InteractionCache(Duration lifetime, LongSupplier nanoClock) {
        ttl = lifetime.toNanos();
        clock = nanoClock;
    }

    synchronized void put(long userId, T value) {
        entries.put(userId, new Entry<>(value, clock.getAsLong()));
    }

    synchronized T get(long userId) {
        Entry<T> entry = entries.get(userId);
        if (entry == null) return null;
        if (clock.getAsLong() - entry.writtenAt() >= ttl) {
            entries.remove(userId);
            return null;
        }
        return entry.value();
    }

    synchronized T getAndTouch(long userId) {
        T value = get(userId);
        if (value != null) put(userId, value);
        return value;
    }

    // Paging must neither extend the original deadline nor revive an old search.
    synchronized void replaceIfCurrent(long userId, T previous, T next) {
        if (previous != null && get(userId) == previous) {
            entries.put(userId, new Entry<>(next, entries.get(userId).writtenAt()));
        }
    }

    synchronized T remove(long userId) {
        T value = get(userId);
        entries.remove(userId);
        return value;
    }

    synchronized void cleanup() {
        long now = clock.getAsLong();
        entries.values().removeIf(entry -> now - entry.writtenAt() >= ttl);
    }

    synchronized List<T> snapshot() {
        cleanup();
        return entries.values().stream().map(Entry::value).toList();
    }
}
