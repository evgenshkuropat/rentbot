package com.yourapp.rentbot.service;

import com.yourapp.rentbot.service.dto.ListingDto;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import com.yourapp.rentbot.repo.SentLogRepo;

class CacheLifecycleTest {
    @Test void detailsEvictLeastRecentlyUsedAndPurgeStaleUrls() {
        var now = new AtomicLong();
        var cache = new DetailCache<Long>(expiry -> expiry > now.get());
        for (int i = 0; i < DetailCache.CAPACITY; i++) cache.put("url" + i, 10L);
        assertThat(cache.get("url0")).isEqualTo(10L);
        cache.put("extra", 20L);
        assertThat(cache.get("url1")).isNull();
        assertThat(cache.get("url0")).isEqualTo(10L);
        now.set(10L);
        assertThat(cache.get("url0")).isNull();
        for (int i = 0; i < 128; i++) cache.put("fresh", 20L);
        now.set(0L);
        assertThat(cache.get("url2")).isNull();
        assertThat(cache.get("extra")).isEqualTo(20L);
    }

    private ListingDto row(int price) {
        return new ListingDto("Flat", price, "https://example.test/a", "2+kk", "Kolín", "", "test", null);
    }

    @Test void sharedButtonsKeepLatestLifetimeWithoutRevivingExpiredTokens() {
        var now = new AtomicLong();
        var cache = new ListingCacheService(now::get);
        String token = cache.put(row(12000));
        assertThat(IntStream.range(0, 10000).parallel().mapToObj(i -> cache.put(row(12000)))
                .distinct().toList()).containsExactly(token);
        String changed = cache.put(row(13000));
        assertThat(changed).isNotEqualTo(token);
        now.set(Duration.ofHours(5).toMillis());
        assertThat(cache.put(row(12000))).isEqualTo(token);
        now.set(Duration.ofHours(7).toMillis());
        cache.cleanupExpiredEntries();
        assertThat(cache.get(changed)).isNull();
        assertThat(cache.put(row(13000))).isNotEqualTo(changed);
        assertThat(cache.get(token)).isEqualTo(row(12000));
        now.set(Duration.ofHours(12).toMillis());
        assertThat(cache.put(row(12000))).isNotEqualTo(token);
        assertThat(cache.get(token)).isNull();
    }

    @Test void cleanupStopsAfterPartialBatchOrAtDailyLimit() {
        var repo = mock(SentLogRepo.class);
        var cleanup = new SentLogCleanupService(repo, 90);
        when(repo.deleteExpiredBatch(any(), eq(1000))).thenReturn(1000, 12);
        cleanup.cleanupOldSentLogs();
        verify(repo, times(2)).deleteExpiredBatch(any(), eq(1000));
        reset(repo);
        when(repo.deleteExpiredBatch(any(), eq(1000))).thenReturn(1000);
        cleanup.cleanupOldSentLogs();
        verify(repo, times(200)).deleteExpiredBatch(any(), eq(1000));
    }
}
