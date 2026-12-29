package com.yourapp.rentbot.repo;

import com.yourapp.rentbot.domain.PremiumSearch;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.List;

public interface PremiumSearchRepo extends JpaRepository<PremiumSearch, Long> {
    Optional<PremiumSearch> findByTelegramUserId(Long telegramUserId);
    @Query("""
            select s from PremiumSearch s left join fetch s.region left join fetch s.regionGroup
            where s.telegramUserId = :userId and s.active = true
            """)
    Optional<PremiumSearch> findByTelegramUserIdAndActiveTrue(@Param("userId") Long telegramUserId);
    @Query("select s from PremiumSearch s left join fetch s.region left join fetch s.regionGroup where s.active = true")
    List<PremiumSearch> findByActiveTrue();

    @Query("""
        select count(search) from PremiumSearch search
        where search.active = true
          and exists (select user from UserFilter user
                      where user.telegramUserId = search.telegramUserId and user.premiumUntil > :now)
    """)
    long countActiveForPremiumUsers(@Param("now") java.time.Instant now);
}
