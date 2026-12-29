package com.yourapp.rentbot.repo;

import com.yourapp.rentbot.domain.UserFilter;
import com.yourapp.rentbot.flow.FlowStep;
import com.yourapp.rentbot.i18n.Language;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.repository.query.Param;


import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface UserFilterRepo extends JpaRepository<UserFilter, Long> {

    @Query("""
        select distinct uf
        from UserFilter uf
        left join fetch uf.region
        left join fetch uf.regionGroup
        where uf.active = true
    """)
    List<UserFilter> findAllActiveFull();

    @Query("""
        select uf from UserFilter uf
        left join fetch uf.region
        left join fetch uf.regionGroup
        where uf.active = false and uf.premiumUntil > :now
          and exists (select s.id from PremiumSearch s
                      where s.telegramUserId = uf.telegramUserId and s.active = true)
    """)
    List<UserFilter> findPremiumOnlyFull(@Param("now") Instant now);

    @Query("""
        select uf
        from UserFilter uf
        left join fetch uf.region
        left join fetch uf.regionGroup
        where uf.telegramUserId = :id
    """)
    Optional<UserFilter> findFullById(@Param("id") Long id);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from UserFilter u where u.telegramUserId = :id")
    Optional<UserFilter> lockForPayment(@Param("id") Long id);

    long countByActiveTrue();

    long countByLanguage(Language language);

    long countByOnboardedTrue();

    long countByOnboardedFalse();

    long countByLayoutIsNotNull();

    long countByMaxPriceIsNotNull();

    long countByLayout(String layout);

    long countByStep(FlowStep step);

    long countByStepAndActiveTrue(FlowStep step);

    long countByUpdatedAtAfter(Instant instant);

    @Query("select avg(uf.maxPrice) from UserFilter uf where uf.maxPrice is not null")
    Double findAverageMaxPrice();

    @Query("""
        select uf
        from UserFilter uf
        left join fetch uf.region
        left join fetch uf.regionGroup
        where uf.active = true
          and (
              uf.updatedAt is null
              or uf.updatedAt < :staleBefore
          )
          and (
              uf.reactivationSentAt is null
              or uf.reactivationSentAt < :canSendAgainBefore
          )
        order by uf.updatedAt asc
    """)
    List<UserFilter> findReactivationCandidates(@Param("staleBefore") Instant staleBefore,
                                                @Param("canSendAgainBefore") Instant canSendAgainBefore,
                                                Pageable pageable);

    @Query("""
        select uf
        from UserFilter uf
        left join fetch uf.region
        left join fetch uf.regionGroup
        where uf.active = false
          and uf.onboarded = true
          and uf.step = com.yourapp.rentbot.flow.FlowStep.CONFIRM
          and not exists (
              select f.id from SearchStopFeedback f
              where f.telegramUserId = uf.telegramUserId
                and f.reason in ('FOUND_HOME', 'TOO_MANY')
                and f.id = (select max(lastStop.id) from SearchStopFeedback lastStop
                            where lastStop.telegramUserId = uf.telegramUserId)
          )
          and uf.region is not null
          and uf.layout is not null
          and (uf.premiumUntil is null or uf.premiumUntil <= :now)
          and (uf.updatedAt is null or uf.updatedAt < :staleBefore)
          and (
              uf.inactiveReactivationSentAt is null
              or uf.inactiveReactivationSentAt < :canSendAgainBefore
          )
        order by uf.updatedAt asc
    """)
    List<UserFilter> findInactiveReactivationCandidates(@Param("now") Instant now,
                                                        @Param("staleBefore") Instant staleBefore,
                                                        @Param("canSendAgainBefore") Instant canSendAgainBefore,
                                                        Pageable pageable);

    @Query("""
        select uf
        from UserFilter uf
        left join fetch uf.region
        left join fetch uf.regionGroup
        where uf.active = true
          and uf.onboarded = true
          and uf.region is not null
          and uf.layout is not null
          and uf.step = com.yourapp.rentbot.flow.FlowStep.CONFIRM
          and (uf.searchStatusSentAt is null or uf.searchStatusSentAt < :freeSince)
          and (uf.updatedAt is null or uf.updatedAt <= :freeSince
               or (uf.premiumUntil > :now and uf.updatedAt <= :premiumSince))
          and not exists (
              select sl.id from SentLog sl
              where sl.telegramUserId = uf.telegramUserId
                and sl.pendingUntil is null and sl.sentAt > :freeSince
                and (uf.premiumUntil is null or uf.premiumUntil <= :now or sl.sentAt > :premiumSince)
          )
        order by uf.searchStatusSentAt asc nulls first, uf.telegramUserId
    """)
    List<UserFilter> findSearchStatusCandidates(@Param("now") Instant now,
                                                @Param("freeSince") Instant freeSince,
                                                @Param("premiumSince") Instant premiumSince,
                                                Pageable pageable);

    @Transactional
    @Modifying
    @Query("update UserFilter u set u.inactiveReactivationSentAt = :now where u.telegramUserId = :id")
    void markInactiveReminder(@Param("id") Long id, @Param("now") Instant now);

    @Transactional
    @Modifying
    @Query("update UserFilter u set u.searchStatusSentAt = :now where u.telegramUserId = :id")
    void markSearchStatus(@Param("id") Long id, @Param("now") Instant now);

    @Transactional
    @Modifying
    @Query("update UserFilter u set u.active = false, u.inactiveReactivationSentAt = :now where u.telegramUserId = :id and u.active = true")
    void markStatusUnreachable(@Param("id") Long id, @Param("now") Instant now);

    long countBySearchStatusSentAtAfter(Instant cutoff);

    long countByPremiumUntilAfter(Instant now);

    long countByPremiumUntilAfterAndPremiumUntilLessThanEqual(Instant now, Instant expiresBefore);

    @Query("""
        select uf from UserFilter uf
        where uf.premiumUntil > :now
          and (uf.premiumActivatedAt is null or uf.premiumActivatedAt <= :activatedBefore)
          and uf.premiumSecondSearchReminderSentAt is null
        order by uf.premiumActivatedAt asc
    """)
    List<UserFilter> findPremiumSecondSearchReminderCandidates(@Param("now") Instant now,
                                                               @Param("activatedBefore") Instant activatedBefore);

    @Query("""
        select uf
        from UserFilter uf
        where uf.premiumUntil > :from
          and uf.premiumUntil <= :to
          and (uf.premiumExpiryReminderSentAt is null or uf.premiumExpiryReminderSentAt < uf.premiumUntil)
        order by uf.premiumUntil asc
    """)
    List<UserFilter> findPremiumExpiryReminderCandidates(@Param("from") Instant from, @Param("to") Instant to);

    @Query("""
        select uf
        from UserFilter uf
        where uf.active = true
          and uf.milestone1500SentAt is null
          and uf.telegramUserId is not null
        order by uf.updatedAt desc
    """)
    List<UserFilter> findMilestone1500Candidates(Pageable pageable);
}
