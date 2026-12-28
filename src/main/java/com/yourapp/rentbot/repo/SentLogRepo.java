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
    @org.springframework.data.jpa.repository.Modifying
    @Query(value = """
            delete from sent_log where pending_until is null and sent_at < :cutoff and id in (
                select id from sent_log where pending_until is null and sent_at < :cutoff
                order by sent_at, id limit :batchSize
            )
            """, nativeQuery = true)
    int deleteExpiredBatch(@Param("cutoff") Instant cutoff, @Param("batchSize") int batchSize);

    @Transactional
    @org.springframework.data.jpa.repository.Modifying
    @Query("delete from SentLog s where s.pendingUntil <= :now")
    int releaseExpired(@Param("now") Instant now);

    long countBySentAtAfterAndPendingUntilIsNull(Instant cutoff);

    boolean existsByTelegramUserIdAndSentAtAfterAndPendingUntilIsNull(Long telegramUserId, Instant cutoff);

    long countByTelegramUserIdAndPendingUntilIsNull(Long telegramUserId);

    List<SentLog> findTop8ByTelegramUserIdAndPendingUntilIsNullOrderBySentAtDesc(Long telegramUserId);

}
