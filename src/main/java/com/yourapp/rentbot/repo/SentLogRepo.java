package com.yourapp.rentbot.repo;

import com.yourapp.rentbot.domain.SentLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface SentLogRepo extends JpaRepository<SentLog, Long> {
    record DeliveryHistory(String listingKey, String flatFingerprint, Instant sentAt) {}

    @Query("""
            select s.listingKey, s.flatFingerprint, s.sentAt from SentLog s where s.telegramUserId = :userId
            and (s.listingKey in :links or (s.sentAt >= :since and s.flatFingerprint in :fingerprints))
            """)
    List<DeliveryHistory> findDeliveryHistory(@Param("userId") Long userId, @Param("links") Collection<String> links,
                                      @Param("fingerprints") Collection<String> fingerprints, @Param("since") Instant since);

    @org.springframework.data.jpa.repository.Query("select s.listingKey from SentLog s where s.telegramUserId = :userId and s.listingKey in :links")
    java.util.Set<String> findSentKeys(@org.springframework.data.repository.query.Param("userId") Long userId,
                                     @org.springframework.data.repository.query.Param("links") java.util.Collection<String> links);

    boolean existsByTelegramUserIdAndListingKey(Long telegramUserId, String listingKey);

    @Transactional
    long deleteBySentAtBefore(Instant cutoff);

    long countBySentAtAfter(Instant cutoff);

    boolean existsByTelegramUserIdAndSentAtAfter(Long telegramUserId, Instant cutoff);

    long countByTelegramUserId(Long telegramUserId);

    List<SentLog> findTop8ByTelegramUserIdOrderBySentAtDesc(Long telegramUserId);

}
