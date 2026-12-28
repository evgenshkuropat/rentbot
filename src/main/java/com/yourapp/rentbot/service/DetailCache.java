package com.yourapp.rentbot.service;

import java.util.LinkedHashMap;
import java.util.function.Predicate;

/** Per-source LRU. Sweep cold URLs periodically even if nobody requests them again. */
final class DetailCache<V> {
    static final int CAPACITY = 4096;
    private final LinkedHashMap<String, V> entries = new LinkedHashMap<>(64, 0.75f, true);
    private final Predicate<V> fresh;
    private int writes;

    DetailCache(Predicate<V> fresh) {
        this.fresh = fresh;
    }

    synchronized V get(String url) {
        V value = entries.get(url);
        if (value != null && !fresh.test(value)) {
            entries.remove(url);
            return null;
        }
        return value;
    }

    synchronized void put(String url, V value) {
        if (++writes >= 128) {
            entries.values().removeIf(fresh.negate());
            writes = 0;
        }
        entries.put(url, value);
        if (entries.size() > CAPACITY) entries.pollFirstEntry();
    }
}
