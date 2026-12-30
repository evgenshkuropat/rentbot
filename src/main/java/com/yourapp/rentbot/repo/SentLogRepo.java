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
    record SentCounts(String link, long day, long week) {}

    @Query("""
            select s.listingKey, sum(case when s.sentAt >= :day then 1L else 0L end), count(s)
            from SentLog s where s.pendingUntil is null and s.sentAt >= :week and s.sentAt < :endTime
            group by s.listingKey
            """)
    List<SentCounts> confirmedByLink(@Param("day") Instant day, @Param("week") Instant week,
                                     @Param("endTime") Instant endTime);

    record DeliveryHistory(Long telegramUserId, String listingKey, String flatFingerprint, Instant sentAt) {}

    @Query("""
            select s.telegramUserId, s.listingKey, s.flatFingerprint, s.sentAt from SentLog s where s.telegramUserId in :userIds
            and (s.listingKey in :links or (s.sentAt >= :since and s.flatFingerprint in :fingerprints))
            """)
    List<DeliveryHistory> findDeliveryHistory(@Param("userIds") Collection<Long> userIds, @Param("links") Collection<String> links,
                                      @Param("fingerprints") Collection<String> fingerprints, @Param("since") Instant since);

    @Query("""
            select s.telegramUserId, s.listingKey, s.flatFingerprint, s.sentAt from SentLog s
            where s.telegramUserId in :userIds and s.listingKey in :links
            """)
    List<DeliveryHistory> findExactHistory(@Param("userIds") Collection<Long> userIds,
                                           @Param("links") Collection<String> links);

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

    @Transactional
    @org.springframework.data.jpa.repository.Modifying
    @Query("delete from SentLog s where s.pendingUntil <= :now and s.id not in :protectedIds")
    int releaseExpiredExcept(@Param("now") Instant now, @Param("protectedIds") Collection<Long> protectedIds);

    @Transactional
    @org.springframework.data.jpa.repository.Modifying
    @Query("""
            update SentLog s set s.pendingUntil = null, s.sentAt = :sentAt
            where s.id = :id and s.pendingUntil is not null
            """)
    int confirmDelivery(@Param("id") Long id, @Param("sentAt") Instant sentAt);

    long countBySentAtAfterAndPendingUntilIsNull(Instant cutoff);

    long countByTelegramUserIdAndPendingUntilIsNull(Long telegramUserId);

    List<SentLog> findTop8ByTelegramUserIdAndPendingUntilIsNullOrderBySentAtDesc(Long telegramUserId);

}
