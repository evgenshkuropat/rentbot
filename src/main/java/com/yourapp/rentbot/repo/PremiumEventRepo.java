package com.yourapp.rentbot.repo;

import com.yourapp.rentbot.domain.PremiumEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.Instant;

public interface PremiumEventRepo extends JpaRepository<PremiumEvent, Long> {
    record EventCount(PremiumEvent.Type type, long events, long users) {}

    @Query("""
            select e.type, count(e), count(distinct e.telegramUserId) from PremiumEvent e
            where e.createdAt >= :cutoff and e.type in :types group by e.type
            """)
    java.util.List<EventCount> countsSince(@Param("cutoff") Instant cutoff,
                                          @Param("types") java.util.Collection<PremiumEvent.Type> types);

    boolean existsByTelegramUserIdAndType(Long telegramUserId, PremiumEvent.Type type);

    boolean existsByTelegramUserIdAndTypeAndCreatedAtAfter(Long telegramUserId,
                                                            PremiumEvent.Type type,
                                                            Instant cutoff);

    @Query("select count(event) from PremiumEvent event where event.type = :type and event.createdAt >= :cutoff")
    long countEventsByTypeSince(@Param("type") PremiumEvent.Type type, @Param("cutoff") Instant cutoff);

    @Query("select count(distinct event.telegramUserId) from PremiumEvent event where event.type = :type and event.createdAt >= :cutoff")
    long countDistinctUsersByTypeSince(@Param("type") PremiumEvent.Type type, @Param("cutoff") Instant cutoff);
}
