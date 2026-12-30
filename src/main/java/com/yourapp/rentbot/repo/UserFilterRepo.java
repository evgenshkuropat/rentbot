package com.yourapp.rentbot.repo;

import com.yourapp.rentbot.domain.UserFilter;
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

    @Query("""
        select count(u) > 0 from UserFilter u
        where u.telegramUserId = :id
          and (u.premiumActivatedAt is null or u.premiumActivatedAt < :created)
          and not exists (select p.id from PremiumPaymentRequest p
                          where p.telegramUserId = :id and p.status = :pending)
        """)
    boolean canCheckoutStars(@Param("id") Long id, @Param("created") Instant created,
                             @Param("pending") com.yourapp.rentbot.domain.PremiumPaymentRequest.Status pending);

    interface UserStats {
        long getUsers();
        long getActive();
        long getOnboarded();
        long getUkrainianUsers();
        long getRussianUsers();
        long getCzechUsers();
        long getEnglishUsers();
        long getLayoutChosen();
        long getPriceChosen();
        Double getAveragePrice();
        long getLayoutRoom();
        long getLayout1();
        long getLayout2();
        long getLayout3();
        long getLayout4();
        long getCityStep();
        long getDistrictStep();
        long getLayoutStep();
        long getPriceStep();
        long getConfirmStep();
        long getConfirmActiveStep();
        long getUpdated24h();
        long getUpdated7d();
    }

    @Query("""
        select count(u) as users,
               count(case when u.active = true then 1 end) as active,
               count(case when u.onboarded = true then 1 end) as onboarded,
               count(case when u.language = com.yourapp.rentbot.i18n.Language.UA then 1 end) as ukrainianUsers,
               count(case when u.language = com.yourapp.rentbot.i18n.Language.RU then 1 end) as russianUsers,
               count(case when u.language = com.yourapp.rentbot.i18n.Language.CZ then 1 end) as czechUsers,
               count(case when u.language = com.yourapp.rentbot.i18n.Language.EN then 1 end) as englishUsers,
               count(u.layout) as layoutChosen,
               count(u.maxPrice) as priceChosen,
               avg(u.maxPrice) as averagePrice,
               count(case when u.layout = 'ROOM' then 1 end) as layoutRoom,
               count(case when u.layout = '1' then 1 end) as layout1,
               count(case when u.layout = '2' then 1 end) as layout2,
               count(case when u.layout = '3' then 1 end) as layout3,
               count(case when u.layout = '4' then 1 end) as layout4,
               count(case when u.step = com.yourapp.rentbot.flow.FlowStep.CITY then 1 end) as cityStep,
               count(case when u.step = com.yourapp.rentbot.flow.FlowStep.DISTRICT_GROUP then 1 end) as districtStep,
               count(case when u.step = com.yourapp.rentbot.flow.FlowStep.LAYOUT then 1 end) as layoutStep,
               count(case when u.step = com.yourapp.rentbot.flow.FlowStep.MAX_PRICE then 1 end) as priceStep,
               count(case when u.step = com.yourapp.rentbot.flow.FlowStep.CONFIRM then 1 end) as confirmStep,
               count(case when u.step = com.yourapp.rentbot.flow.FlowStep.CONFIRM and u.active = true then 1 end) as confirmActiveStep,
               count(case when u.updatedAt > :dayAgo then 1 end) as updated24h,
               count(case when u.updatedAt > :weekAgo then 1 end) as updated7d
        from UserFilter u
    """)
    UserStats userStats(@Param("dayAgo") Instant dayAgo, @Param("weekAgo") Instant weekAgo);

    @Transactional
    @Modifying
    @Query("update UserFilter u set u.active = false where u.telegramUserId = :id and u.active = true")
    void deactivateSearch(@Param("id") Long id);

    boolean existsByTelegramUserIdAndActiveAndUpdatedAt(Long telegramUserId, boolean active, Instant updatedAt);

    @Modifying
    @Query("update PremiumSearch s set s.active = false where s.telegramUserId = :id and s.active = true")
    void disableUnreachablePremiumSearch(@Param("id") Long id);

    @Transactional
    default void disableUnreachableSearches(Long id, Instant now) {
        markStatusUnreachable(id, now);
        disableUnreachablePremiumSearch(id);
    }

    @Transactional
    @Modifying
    @Query("update UserFilter u set u.reactivationSentAt = :now where u.telegramUserId = :id")
    void markReactivation(@Param("id") Long id, @Param("now") Instant now);

    @Transactional
    @Modifying
    @Query("update UserFilter u set u.milestone1500SentAt = :now where u.telegramUserId = :id")
    void markMilestone(@Param("id") Long id, @Param("now") Instant now);

    @Transactional
    @Modifying
    @Query("""
        update UserFilter u set u.premiumExpiryReminderSentAt = :now
        where u.telegramUserId = :id and u.premiumUntil = :until
    """)
    void markPremiumExpiry(@Param("id") Long id, @Param("until") Instant until, @Param("now") Instant now);

    @Transactional
    @Modifying
    @Query("""
        update UserFilter u set u.premiumSecondSearchReminderSentAt = :now
        where u.telegramUserId = :id and u.premiumUntil = :until
    """)
    void markSecondSearchReminder(@Param("id") Long id, @Param("until") Instant until, @Param("now") Instant now);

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
    @Query("update UserFilter u set u.active = false, u.updatedAt = :now, u.inactiveReactivationSentAt = :now where u.telegramUserId = :id")
    void markStatusUnreachable(@Param("id") Long id, @Param("now") Instant now);

    long countBySearchStatusSentAtAfter(Instant cutoff);

    long countByPremiumUntilAfter(Instant now);

    long countByPremiumUntilAfterAndPremiumUntilLessThanEqual(Instant now, Instant expiresBefore);

    @Query("""
        select uf from UserFilter uf
        where uf.premiumUntil > :now
          and (uf.premiumActivatedAt is null or uf.premiumActivatedAt <= :activatedBefore)
          and uf.premiumSecondSearchReminderSentAt is null
          and not exists (select s.id from PremiumSearch s
                          where s.telegramUserId = uf.telegramUserId and s.active = true)
        order by uf.premiumActivatedAt asc
    """)
    List<UserFilter> findPremiumSecondSearchReminderCandidates(@Param("now") Instant now,
                                                               @Param("activatedBefore") Instant activatedBefore);

    @Query("""
        select uf
        from UserFilter uf
        where uf.premiumUntil > :from
          and uf.premiumUntil <= :to
          and (uf.premiumExpiryReminderSentAt is null or uf.premiumExpiryReminderSentAt < uf.premiumActivatedAt)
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
