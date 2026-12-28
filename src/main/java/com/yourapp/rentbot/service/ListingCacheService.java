package com.yourapp.rentbot.service;

import com.yourapp.rentbot.service.dto.ListingDto;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;
import java.util.HashMap;
import java.util.function.LongSupplier;

@Service
public class ListingCacheService {

    private static final long CACHE_TTL_MILLIS = 6 * 60 * 60 * 1000L;

    private final Map<String, CacheEntry> listingCache = new HashMap<>();
    private final Map<ListingDto, String> tokens = new HashMap<>();
    private final LongSupplier clock;

    public ListingCacheService() {
        this(System::currentTimeMillis);
    }

    ListingCacheService(LongSupplier clock) {
        this.clock = clock;
    }

    public synchronized String put(ListingDto dto) {
        long now = clock.getAsLong();
        String token = tokens.get(dto);
        if (token != null && now - listingCache.get(token).createdAtMillis() > CACHE_TTL_MILLIS) {
            listingCache.remove(token);
            token = null;
        }
        if (token == null) {
            token = UUID.randomUUID().toString();
            tokens.put(dto, token);
        }
        listingCache.put(token, new CacheEntry(dto, now));
        return token;
    }

    public synchronized ListingDto get(String token) {
        CacheEntry entry = listingCache.get(token);
        if (entry == null) return null;
        if (clock.getAsLong() - entry.createdAtMillis() > CACHE_TTL_MILLIS) {
            listingCache.remove(token);
            tokens.remove(entry.listing());
            return null;
        }
        return entry.listing();
    }

    @Scheduled(fixedDelayString = "${rentbot.cache.cleanup-delay-ms:3600000}")
    public synchronized void cleanupExpiredEntries() {
        long cutoff = clock.getAsLong() - CACHE_TTL_MILLIS;
        listingCache.values().removeIf(entry -> {
            if (entry.createdAtMillis() >= cutoff) return false;
            tokens.remove(entry.listing());
            return true;
        });
    }

    private record CacheEntry(ListingDto listing, long createdAtMillis) {}
}
