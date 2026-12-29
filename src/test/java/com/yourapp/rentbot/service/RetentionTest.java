package com.yourapp.rentbot.service;

import com.yourapp.rentbot.domain.*;
import com.yourapp.rentbot.flow.FlowStep;
import com.yourapp.rentbot.repo.*;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.data.domain.PageRequest;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@DataJpaTest(showSql = false, properties = {
        "spring.config.name=repost-test", "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
class RetentionTest {
    @Autowired UserFilterRepo users;
    @Autowired SearchStopFeedbackRepo stops;
    @Autowired EntityManager em;
    final Instant now = Instant.parse("2026-12-29T12:00:00Z");
    Region region;

    @BeforeEach void setup() {
        region = new Region();
        region.setCode("TEST");
        region.setTitle("Test");
        em.persist(region);
    }

    private Instant ago(int days) { return now.minus(days, ChronoUnit.DAYS); }

    private UserFilter filter(long id, boolean active) {
        UserFilter user = new UserFilter();
        user.setTelegramUserId(id);
        user.setRegion(region);
        user.setLayout("2");
        user.setStep(FlowStep.CONFIRM);
        user.setActive(active);
        user.setOnboarded(true);
        user.setUpdatedAt(ago(31));
        em.persist(user);
        return user;
    }

    private void delivery(long user, int days, boolean pending) {
        SentLog log = new SentLog();
        log.setTelegramUserId(user);
        log.setListingKey("flat");
        log.setSentAt(ago(days));
        if (pending) log.setPendingUntil(now.plusSeconds(60));
        em.persist(log);
    }

    @Test void eligibleUsersAreSelectedBeforeLimitAndReservationsAreNotDeliveries() {
        filter(1, true);
        delivery(1, 1, false);
        filter(2, true).setUpdatedAt(ago(3));
        filter(3, true);
        delivery(3, 0, true);
        filter(4, true);
        assertThat(users.findSearchStatusCandidates(now, ago(7), ago(4), PageRequest.of(0, 1)))
                .extracting(UserFilter::getTelegramUserId).containsExactly(3L);
    }

    @Test void premiumHasShorterQuietPeriodButSameWeeklyFrequency() {
        for (long id = 1; id <= 5; id++) {
            UserFilter user = filter(id, true);
            if (id > 1) user.setPremiumUntil(id == 2 ? now : now.plusSeconds(600));
            if (id == 3) user.setSearchStatusSentAt(ago(6));
            user.setUpdatedAt(ago(5));
            delivery(id, id == 4 ? 3 : 5, false);
        }
        assertThat(users.findSearchStatusCandidates(now, ago(7), ago(4), PageRequest.of(0, 10)))
                .extracting(UserFilter::getTelegramUserId).containsExactly(5L);
    }

    private void stop(long id, String reason) {
        Long key = stops.saveAndFlush(new SearchStopFeedback(id)).getId();
        if (reason != null) stops.answer(key, id, reason, now);
    }

    @Test void inactiveReminderRespectsLastStopCompletedFiltersAndCooldowns() {
        for (long id = 1; id <= 8; id++) filter(id, false);
        stop(1, "FOUND_HOME");
        stop(2, "TOO_MANY");
        stop(3, "FOUND_HOME");
        stop(3, "PAUSE");
        stop(4, null);
        filter(9, false).setStep(FlowStep.CITY);
        users.findById(5L).orElseThrow().setUpdatedAt(ago(29));
        users.findById(6L).orElseThrow().setInactiveReactivationSentAt(ago(89));
        users.findById(7L).orElseThrow().setPremiumUntil(now.plusSeconds(60));
        users.findById(8L).orElseThrow().setInactiveReactivationSentAt(ago(91));
        assertThat(users.findInactiveReactivationCandidates(now, ago(30), ago(90), PageRequest.of(0, 20)))
                .extracting(UserFilter::getTelegramUserId).containsExactlyInAnyOrder(3L, 4L, 8L);
        assertThat(new SearchStopFeedbackService(stops).adminStats()).contains("Без відповіді: 1");
    }

    @Test void timestampsDoNotRestoreOldFilterState() {
        filter(1, false).setLayout("3");
        filter(2, true);
        filter(3, true);
        em.flush();
        users.markSearchStatus(1L, now);
        users.markInactiveReminder(2L, now);
        users.markStatusUnreachable(3L, now);
        em.clear();
        UserFilter first = users.findById(1L).orElseThrow();
        assertThat(first.isActive()).isFalse();
        assertThat(first.getLayout()).isEqualTo("3");
        assertThat(first.getSearchStatusSentAt()).isEqualTo(now);
        assertThat(users.findById(2L).orElseThrow().isActive()).isTrue();
        assertThat(users.findById(3L).orElseThrow().isActive()).isFalse();
        assertThat(users.findById(3L).orElseThrow().getInactiveReactivationSentAt()).isEqualTo(now);
    }

    @Test void adminCountsUseOneStatementAndRespectWindowBoundaries() {
        var empty = users.userStats(ago(1), ago(7));
        assertThat(empty.getUsers()).isZero();
        assertThat(empty.getAveragePrice()).isNull();
        var first = filter(11, true);
        first.setUpdatedAt(now);
        first.setMaxPrice(17000);
        var second = filter(12, false);
        second.setLanguage(com.yourapp.rentbot.i18n.Language.CZ);
        second.setLayout("ROOM");
        second.setUpdatedAt(ago(1));
        var third = filter(13, false);
        third.setStep(FlowStep.CITY);
        third.setLayout(null);
        third.setMaxPrice(18001);
        third.setUpdatedAt(ago(7));
        em.flush();
        em.clear();
        var statements = new java.util.concurrent.atomic.AtomicInteger();
        em.unwrap(org.hibernate.Session.class).addEventListeners(new org.hibernate.BaseSessionEventListener() {
            @Override public void jdbcPrepareStatementStart() { statements.incrementAndGet(); }
        });
        var counts = users.userStats(ago(1), ago(7));
        assertThat(counts.getUsers()).isEqualTo(3);
        assertThat(counts.getActive()).isOne();
        assertThat(counts.getCzechUsers()).isOne();
        assertThat(counts.getUkrainianUsers()).isEqualTo(2);
        assertThat(counts.getConfirmStep()).isEqualTo(2);
        assertThat(counts.getConfirmActiveStep()).isOne();
        assertThat(counts.getCityStep()).isOne();
        assertThat(counts.getLayoutChosen()).isEqualTo(2);
        assertThat(counts.getLayoutRoom()).isOne();
        assertThat(counts.getLayout2()).isOne();
        assertThat(counts.getPriceChosen()).isEqualTo(2);
        assertThat(counts.getAveragePrice()).isEqualTo(17500.5);
        assertThat(counts.getUpdated24h()).isOne();
        assertThat(counts.getUpdated7d()).isEqualTo(2);
        assertThat(statements.get()).isOne();
    }

    @Test void secondSearchReminderExcludesActiveSearchAndSentReminder() {
        Instant expiry = now.plusSeconds(600);
        for (long id = 1; id <= 3; id++) {
            filter(id, true).setPremiumUntil(expiry);
            if (id == 3) continue;
            var search = new PremiumSearch();
            search.setTelegramUserId(id);
            search.setActive(id == 1);
            em.persist(search);
        }
        users.markSecondSearchReminder(3L, expiry, now);
        em.clear();
        assertThat(users.findPremiumSecondSearchReminderCandidates(now, ago(1)))
                .extracting(UserFilter::getTelegramUserId).containsExactly(2L);
    }

    @Test void lateReminderUpdatesCannotOverwriteRenewalOrFilters() {
        var user = filter(1, true);
        user.setPremiumUntil(ago(-3));
        user.setPremiumActivatedAt(ago(5));
        user.setLayout("3");
        em.flush();
        users.markMilestone(1L, now);
        users.markReactivation(1L, now);
        users.deactivateSearch(1L);
        users.markPremiumExpiry(1L, ago(-2), now);
        users.markSecondSearchReminder(1L, ago(-2), now);
        em.clear();
        var saved = users.findById(1L).orElseThrow();
        assertThat(saved.getPremiumUntil()).isEqualTo(ago(-3));
        assertThat(saved.getPremiumSecondSearchReminderSentAt()).isNull();
        assertThat(saved.getPremiumExpiryReminderSentAt()).isNull();
        assertThat(saved.getMilestone1500SentAt()).isEqualTo(now);
        assertThat(saved.getReactivationSentAt()).isEqualTo(now);
        assertThat(saved.isActive()).isFalse();
        assertThat(saved.getLayout()).isEqualTo("3");
        assertThat(users.findPremiumExpiryReminderCandidates(ago(-2), ago(-3))).hasSize(1);
        users.markPremiumExpiry(1L, ago(-3), now);
        em.clear();
        assertThat(users.findPremiumExpiryReminderCandidates(ago(-2), ago(-3))).isEmpty();
    }

    @Test void metricsFailureDoesNotInterruptUserAction() {
        var events = mock(ReactivationEventRepo.class);
        when(events.save(any())).thenThrow(new org.springframework.dao.DataIntegrityViolationException("test"));
        new ReactivationMetricsService(events).record(1L, ReactivationEvent.Type.CLICKED);
        var status = mock(SearchStatusEventRepo.class);
        when(status.save(any())).thenThrow(new org.springframework.transaction.TransactionSystemException("test"));
        new SearchStatusMetricsService(status).record(1L, SearchStatusEvent.Type.SENT);
    }
}
