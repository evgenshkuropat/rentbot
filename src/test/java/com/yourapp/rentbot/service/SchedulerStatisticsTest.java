package com.yourapp.rentbot.service;

import com.yourapp.rentbot.domain.PremiumSearch;
import com.yourapp.rentbot.domain.Region;
import com.yourapp.rentbot.domain.UserFilter;
import com.yourapp.rentbot.repo.UserFilterRepo;
import com.yourapp.rentbot.service.dto.ListingDto;
import com.yourapp.rentbot.service.dto.ListingSourceCounts;
import com.yourapp.rentbot.service.dto.ParserRunStats;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import java.util.List;
import java.util.Optional;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SchedulerStatisticsTest {
    @Mock UserFilterRepo users;
    @Mock ParserService parsers;
    @Mock NotificationService notifications;
    @Mock PremiumService premium;
    @Mock PremiumOfferService offers;

    @Test
    void everyAttemptHasExactlyOneOutcomeAndSnapshotResetsOnEmptyCycle() throws Exception {
        var user = user(1);
        var rows = rows();
        when(users.findAllActiveFull()).thenReturn(List.of(user), List.of());
        when(parsers.fetchListingsForFilter(user)).thenReturn(rows);
        when(parsers.filterForScheduler(rows, user, java.util.Set.of())).thenReturn(result(rows));
        when(notifications.sendWithOutcome(eq(user), any(), eq(false))).thenReturn(
                NotificationService.DeliveryOutcome.SENT, NotificationService.DeliveryOutcome.ALREADY_SENT,
                NotificationService.DeliveryOutcome.UNAVAILABLE, NotificationService.DeliveryOutcome.INVALID_LINK,
                NotificationService.DeliveryOutcome.FAILED);
        var scheduler = scheduler();
        scheduler.tick();
        assertThat(scheduler.getLastRunStats().totalSent()).isEqualTo(1);
        var timing = scheduler.getLastRunStats().timing();
        assertThat(timing.firstSentMs()).isBetween(0L, timing.cycleMs());
        assertThat(timing.averageReadyToSentMs()).isBetween(0L, timing.firstSentMs());
        assertThat(timing.maxReadyToSentMs()).isEqualTo(timing.averageReadyToSentMs());
        assertThat(scheduler.getLastDeliveryOutcomes().values().stream().mapToInt(Integer::intValue).sum()).isEqualTo(5);
        assertThat(scheduler.getLastDeliveryOutcomes()).containsEntry(NotificationService.DeliveryOutcome.ALREADY_SENT, 1)
                .containsEntry(NotificationService.DeliveryOutcome.UNAVAILABLE, 1)
                .containsEntry(NotificationService.DeliveryOutcome.FAILED, 1);
        scheduler.tick();
        assertThat(scheduler.getLastDeliveryOutcomes()).isEmpty();
        assertThat(scheduler.getLastRunStats().timing().firstSentMs()).isEqualTo(-1);
        assertThat(scheduler.getLastRunStats().timing().averageReadyToSentMs()).isEqualTo(-1);
    }

    @Test
    void countsVerifiedOwnerHitsPerUserAndResetsAllCountersOnEmptyCycle() throws Exception {
        UserFilter first = user(1), second = user(2);
        var rows = rows();
        when(users.findAllActiveFull()).thenReturn(List.of(first, second), List.of());
        when(parsers.fetchListingsForFilter(first)).thenReturn(rows);
        when(parsers.filterForScheduler(rows, first, java.util.Set.of())).thenReturn(result(rows));
        when(parsers.filterForScheduler(rows, second, java.util.Set.of())).thenReturn(result(rows));
        SchedulerService scheduler = scheduler();
        scheduler.tick();
        var snapshot = scheduler.getLastRunStats();
        assertThat(snapshot.totalCandidates()).isEqualTo(10);
        assertThat(snapshot.finalSources().total()).isEqualTo(10);
        assertThat(snapshot.filteredBaseSources().total()).isEqualTo(10);
        assertThat(snapshot.ownerMatches()).isEqualTo(2);
        assertThat(snapshot.ownerMatches()).isEqualTo(snapshot.finalSources().verifiedOwner());
        assertThat(snapshot.usersWithOwnerMatches()).isEqualTo(2);
        assertThat(snapshot.finalSources().possibleOwner()).isEqualTo(2);
        assertThat(snapshot.finalSources().realfree()).isEqualTo(2);
        assertThat(snapshot.finalSources().digireality()).isEqualTo(2);
        assertThat(snapshot.parserRuns()).isEqualTo(1);
        assertThat(snapshot.totalSent()).isZero();

        scheduler.tick();
        var empty = scheduler.getLastRunStats();
        assertThat(empty.filteredBaseSources()).isEqualTo(ListingSourceCounts.empty());
        assertThat(empty.finalSources()).isEqualTo(ListingSourceCounts.empty());
        assertThat(empty.ownerMatches()).isZero();
        assertThat(snapshot.ownerMatches()).isEqualTo(2);
    }

    @Test
    void premiumOwnerPriorityDoesNotMoveSentOwnersAheadOfNewListings() throws Exception {
        var user = user(1);
        var oldOwner = ListingSourceCountsTest.row("Owner");
        var fresh = ListingSourceCountsTest.row("Sreality");
        var rows = List.of(fresh, oldOwner);
        var sent = java.util.Set.of(oldOwner.link());
        when(users.findAllActiveFull()).thenReturn(List.of(user));
        when(premium.isActive(user)).thenReturn(true);
        when(parsers.fetchListingsForFilter(user)).thenReturn(rows);
        when(notifications.alreadySentLinks(1L, rows)).thenReturn(sent);
        when(parsers.filterForScheduler(rows, user, sent)).thenReturn(result(rows));
        when(notifications.sendWithOutcome(user, fresh, true)).thenReturn(NotificationService.DeliveryOutcome.SENT);
        var scheduler = new SchedulerService(users, parsers, notifications, premium, offers, 1, 1);
        scheduler.tick();
        verify(notifications).sendWithOutcome(user, fresh, true);
        verify(notifications, never()).sendWithOutcome(user, oldOwner, true);
        verify(notifications, never()).wasAlreadySent(anyLong(), any());
        assertThat(scheduler.getLastRunStats().totalSendAttempts()).isEqualTo(1);
        assertThat(scheduler.getLastRunStats().totalSkippedByLimit()).isZero();
    }

    @Test
    void batchHistorySkipsOnlyKnownLinksForTheCurrentUser() throws Exception {
        var first = user(1);
        var second = user(2);
        var listing = ListingSourceCountsTest.row("Sreality");
        var rows = List.of(listing);
        var sent = java.util.Set.of(listing.link());
        when(users.findAllActiveFull()).thenReturn(List.of(first, second));
        when(parsers.fetchListingsForFilter(first)).thenReturn(rows);
        when(notifications.historyForUsers(List.of(1L, 2L), rows)).thenReturn(java.util.Map.of(1L, sent));
        when(parsers.filterForScheduler(rows, first, sent)).thenReturn(result(rows));
        when(parsers.filterForScheduler(rows, second, java.util.Set.of())).thenReturn(result(rows));
        when(notifications.sendWithOutcome(second, listing, false)).thenReturn(NotificationService.DeliveryOutcome.SENT);
        var scheduler = scheduler();
        scheduler.tick();
        verify(notifications, never()).sendWithOutcome(first, listing, false);
        verify(notifications).sendWithOutcome(second, listing, false);
        assertThat(scheduler.getLastRunStats().totalSendAttempts()).isEqualTo(2);
        assertThat(scheduler.getLastDeliveryOutcomes()).containsEntry(NotificationService.DeliveryOutcome.ALREADY_SENT, 1)
                .containsEntry(NotificationService.DeliveryOutcome.SENT, 1);
    }

    @Test
    void expiryDuringDeliverySkipsSecondSearchOnlyAndKeepsSharedFlatUnderFreeLimit() throws Exception {
        var user = user(1);
        var search = new PremiumSearch();
        var extra = user(1);
        var rows = rows();
        var active = new java.util.concurrent.atomic.AtomicBoolean(true);
        when(users.findAllActiveFull()).thenReturn(List.of(user));
        when(premium.isActive(user)).thenAnswer(call -> active.get());
        when(premium.findActiveSearch(1L)).thenReturn(Optional.of(search));
        when(premium.asFilter(user, search)).thenReturn(extra);
        when(parsers.fetchListingsForFilter(user)).thenReturn(rows);
        when(parsers.filterForScheduler(rows, user, java.util.Set.of())).thenReturn(result(List.of(rows.get(2))));
        when(parsers.filterForScheduler(rows, extra, java.util.Set.of())).thenReturn(result(rows));
        when(notifications.sendWithOutcome(eq(user), any(), anyBoolean())).thenAnswer(call -> {
            active.set(false);
            return NotificationService.DeliveryOutcome.SENT;
        });
        var scheduler = scheduler();
        scheduler.tick();
        verify(notifications).sendWithOutcome(user, rows.getFirst(), true);
        verify(notifications).sendWithOutcome(user, rows.get(2), false);
        verify(notifications, times(2)).sendWithOutcome(any(), any(), anyBoolean());
        assertThat(scheduler.getLastRunStats().totalSent()).isEqualTo(2);
    }

    @Test
    void overlappingPremiumSearchesCountEachFinalListingOnlyOnce() throws Exception {
        UserFilter user = user(1);
        PremiumSearch search = new PremiumSearch();
        var rows = rows();
        when(users.findAllActiveFull()).thenReturn(List.of(user));
        when(premium.isActive(user)).thenReturn(true);
        when(premium.findActiveSearch(1L)).thenReturn(Optional.of(search));
        when(premium.asFilter(user, search)).thenReturn(user);
        when(parsers.fetchListingsForFilter(user)).thenReturn(rows);
        when(parsers.filterForScheduler(rows, user, java.util.Set.of())).thenReturn(result(rows));
        SchedulerService scheduler = scheduler();
        scheduler.tick();
        var stats = scheduler.getLastRunStats();
        assertThat(stats.aggregateFilteredBase()).isEqualTo(10);
        verify(notifications, times(1)).alreadySentLinks(1L, rows);
        assertThat(stats.aggregateFinal()).isEqualTo(5);
        assertThat(stats.finalSources().total()).isEqualTo(stats.totalCandidates());
        assertThat(stats.ownerMatches()).isEqualTo(1);
        assertThat(stats.finalSources().verifiedOwner()).isEqualTo(1);
        assertThat(stats.finalSources().possibleOwner()).isEqualTo(1);
        assertThat(stats.usersWithOwnerMatches()).isEqualTo(1);
    }

    @Test
    void accountsForRemainingCandidatesWhenUserIsDeactivatedDuringDelivery() throws Exception {
        var user = user(1);
        var rows = rows();
        when(users.findAllActiveFull()).thenReturn(List.of(user));
        when(parsers.fetchListingsForFilter(user)).thenReturn(rows);
        when(parsers.filterForScheduler(rows, user, java.util.Set.of())).thenReturn(result(rows));
        when(notifications.sendWithOutcome(eq(user), any(), eq(false))).thenAnswer(call -> { user.setActive(false); return NotificationService.DeliveryOutcome.BLOCKED; });
        var logger = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger(SchedulerService.class);
        var appender = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        appender.start(); logger.addAppender(appender);
        try {
            var scheduler = scheduler(); scheduler.tick();
            assertThat(scheduler.getLastRunStats().totalSendAttempts()).isEqualTo(1);
            assertThat(appender.list.stream().map(ch.qos.logback.classic.spi.ILoggingEvent::getFormattedMessage))
                    .anyMatch(message -> message.contains("unattemptedInactive=4") && message.contains("unaccounted=0"));
        } finally { logger.detachAppender(appender); appender.stop(); }
    }

    @Test
    void accountsForAlreadySentCandidatesAfterLimitWithoutCountingThemAsNew() throws Exception {
        var user = user(1);
        var rows = new java.util.ArrayList<>(rows()); rows.add(ListingSourceCountsTest.row("Bezrealitky"));
        when(users.findAllActiveFull()).thenReturn(List.of(user));
        when(parsers.fetchListingsForFilter(user)).thenReturn(rows);
        when(parsers.filterForScheduler(rows, user, java.util.Set.of())).thenReturn(result(rows));
        when(notifications.sendWithOutcome(eq(user), any(), eq(false))).thenReturn(NotificationService.DeliveryOutcome.SENT);
        when(notifications.wasAlreadySent(eq(1L), any())).thenReturn(true);
        var logger = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger(SchedulerService.class);
        var appender = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        appender.start(); logger.addAppender(appender);
        try {
            var scheduler = scheduler(); scheduler.tick();
            assertThat(scheduler.getLastRunStats().totalSendAttempts()).isEqualTo(5);
            assertThat(scheduler.getLastRunStats().totalSkippedByLimit()).isZero();
            assertThat(appender.list.stream().map(ch.qos.logback.classic.spi.ILoggingEvent::getFormattedMessage))
                    .anyMatch(message -> message.contains("unattemptedLimitAlreadySent=1") && message.contains("unaccounted=0"));
        } finally { logger.detachAppender(appender); appender.stop(); }
    }

    @Test
    void groupsHistoryInBoundedBatchesAndKeepsPremiumFirstAcrossRegions() throws Exception {
        var group = java.util.stream.LongStream.rangeClosed(1, 65).mapToObj(SchedulerStatisticsTest::user)
                .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
        var brno = user(66);
        brno.getRegion().setCode("BRNO");
        group.add(1, brno);
        var vip = group.getLast();
        var rows = rows();
        when(users.findAllActiveFull()).thenReturn(group);
        when(premium.isActive(any())).thenAnswer(call -> call.getArgument(0) == vip);
        var extra = new PremiumSearch();
        extra.setTelegramUserId(vip.getTelegramUserId());
        extra.setRegion(new Region());
        when(premium.activeSearchesForWarmup()).thenReturn(List.of(extra));
        when(parsers.fetchListingsForFilter(any())).thenReturn(rows);
        when(parsers.filterForScheduler(any(), any(), any())).thenReturn(result(List.of()));
        scheduler().tick();

        verify(parsers).refreshBazosForRegions(argThat(regions ->
                regions.get(0) == vip.getRegion() && regions.get(1) == extra.getRegion()
                        && regions.get(2) == group.getFirst().getRegion()));
        var order = inOrder(parsers);
        order.verify(parsers).filterForScheduler(eq(rows), same(vip), any());
        order.verify(parsers).filterForScheduler(eq(rows), same(group.getFirst()), any());
        order.verify(parsers).filterForScheduler(eq(rows), same(brno), any());
        verify(parsers, times(2)).fetchListingsForFilter(any());
        verify(notifications, times(2)).historyForUsers(argThat(ids -> ids.size() == 32 && !ids.contains(66L)), eq(rows));
        verify(notifications).alreadySentLinks(66L, rows);
        verify(notifications).alreadySentLinks(64L, rows);
        verify(notifications, times(2)).alreadySentLinks(anyLong(), any());
    }

    @Test
    void failedBatchFallsBackToPersonalReads() throws Exception {
        var first = user(1);
        var second = user(2);
        var rows = rows();
        when(users.findAllActiveFull()).thenReturn(List.of(first, second));
        when(parsers.fetchListingsForFilter(first)).thenReturn(rows);
        when(notifications.historyForUsers(any(), any())).thenThrow(new IllegalStateException("test"));
        when(parsers.filterForScheduler(any(), any(), any())).thenReturn(result(List.of()));
        scheduler().tick();
        verify(notifications).alreadySentLinks(1L, rows);
        verify(notifications).alreadySentLinks(2L, rows);
    }

    @Test
    void premiumOnlySearchIsRecheckedAfterWarmup() {
        var vip = user(1);
        vip.setActive(false);
        var search = new PremiumSearch();
        search.setTelegramUserId(1L);
        search.setRegion(vip.getRegion());
        when(premium.activeSearchesForWarmup()).thenReturn(List.of(search));
        when(users.findPremiumOnlyFull(any())).thenReturn(List.of(vip));
        when(premium.isActive(vip)).thenReturn(true);
        when(premium.findActiveSearch(1L)).thenReturn(Optional.empty());
        var scheduler = scheduler();
        scheduler.tick();
        var ordered = inOrder(parsers, premium);
        ordered.verify(parsers).refreshBazosForRegions(List.of(vip.getRegion()));
        ordered.verify(premium).findActiveSearch(1L);
        verify(users, never()).findFullById(any());
        assertThat(scheduler.getLastRunStats().parserRuns()).isZero();
    }

    @Test
    void tenThousandActiveUsersShareRegionalReadsAndKnownListings() throws Exception {
        var group = java.util.stream.LongStream.rangeClosed(1, 10_000).mapToObj(id -> {
            var filter = user(id);
            filter.getRegion().setCode("REGION_" + (id % 29));
            return filter;
        }).toList();
        var rows = rows();
        var links = rows.stream().map(ListingDto::link).collect(java.util.stream.Collectors.toSet());
        when(users.findAllActiveFull()).thenReturn(group);
        when(parsers.fetchListingsForFilter(any())).thenReturn(rows);
        when(notifications.historyForUsers(anyList(), eq(rows))).thenAnswer(call -> {
            List<Long> ids = call.getArgument(0);
            return ids.stream().collect(java.util.stream.Collectors.toMap(id -> id, id -> links));
        });
        when(parsers.filterForScheduler(eq(rows), any(), eq(links))).thenReturn(result(rows));
        var scheduler = scheduler();
        scheduler.tick();

        assertThat(scheduler.completedCycle().regional().total()).isEqualTo(29 * rows.size());
        // Each region has 344 or 345 users, hence 11 reads of up to 32 users each.
        verify(parsers, times(29)).fetchListingsForFilter(any());
        verify(notifications, times(319)).historyForUsers(argThat(ids -> ids.size() <= 32), eq(rows));
        verify(notifications, never()).alreadySentLinks(anyLong(), any());
        verify(notifications, never()).sendWithOutcome(any(), any(), anyBoolean());
        assertThat(scheduler.getLastDeliveryOutcomes())
                .containsOnlyKeys(NotificationService.DeliveryOutcome.ALREADY_SENT)
                .containsEntry(NotificationService.DeliveryOutcome.ALREADY_SENT, 50_000);
    }

    @Test
    void databaseOutageAbortsBatchWithoutIndividualRetriesAndNextCycleRecovers() throws Exception {
        var rows = rows();
        when(users.findAllActiveFull()).thenReturn(List.of(user(1), user(2)));
        when(parsers.fetchListingsForFilter(any())).thenReturn(rows);
        when(notifications.historyForUsers(anyList(), anyList()))
                .thenThrow(new org.springframework.transaction.CannotCreateTransactionException("offline"))
                .thenReturn(java.util.Map.of());
        when(parsers.filterForScheduler(any(), any(), any())).thenReturn(result(List.of()));
        var bot = scheduler();
        org.assertj.core.api.Assertions.assertThatThrownBy(bot::tick)
                .isInstanceOf(org.springframework.transaction.CannotCreateTransactionException.class);
        assertThat(bot.isRunning()).isFalse();
        assertThat(bot.getStartedAt()).isNull();
        assertThat(bot.getLastFailureAt()).isNotNull();
        assertThat(bot.lastIncident().reason()).contains("базою даних");
        assertThat(bot.getLastCompletedAt()).isNull();
        bot.tick();
        assertThat(bot.getLastFailureAt()).isNull();
        assertThat(bot.getLastCompletedAt()).isNotNull();
        assertThat(bot.getLastRunStats().usersProcessed()).isEqualTo(2);
        verify(notifications, never()).alreadySentLinks(anyLong(), any());
    }

    @Test
    void blockedPremiumRecipientDoesNotReceiveFurtherAttemptsInCycle() throws Exception {
        var vip = user(1);
        var rows = rows();
        when(users.findAllActiveFull()).thenReturn(List.of(vip));
        when(premium.isActive(vip)).thenReturn(true);
        when(parsers.fetchListingsForFilter(vip)).thenReturn(rows);
        when(parsers.filterForScheduler(any(), any(), any())).thenReturn(result(rows));
        when(notifications.sendWithOutcome(eq(vip), any(), eq(true)))
                .thenReturn(NotificationService.DeliveryOutcome.BLOCKED);
        var bot = scheduler();
        bot.tick();
        verify(notifications).sendWithOutcome(eq(vip), any(), eq(true));
        assertThat(bot.getLastRunStats().totalSendAttempts()).isOne();
    }

    @Test
    void telegramOutageStopsCycleWithoutReservingEveryListingAndRecovers() throws Exception {
        var user = user(1);
        var rows = rows();
        when(users.findAllActiveFull()).thenReturn(List.of(user));
        when(parsers.fetchListingsForFilter(user)).thenReturn(rows);
        when(parsers.filterForScheduler(any(), any(), any())).thenReturn(result(rows));
        var uncertain = NotificationService.DeliveryOutcome.UNCERTAIN;
        when(notifications.sendWithOutcome(eq(user), any(), eq(false))).thenReturn(
                uncertain, NotificationService.DeliveryOutcome.UNAVAILABLE, uncertain, uncertain,
                NotificationService.DeliveryOutcome.SENT);
        var bot = scheduler();
        org.assertj.core.api.Assertions.assertThatThrownBy(bot::tick).hasMessageContaining("uncertain");
        verify(notifications, times(4)).sendWithOutcome(any(), any(), anyBoolean());
        assertThat(bot.isRunning()).isFalse();
        assertThat(bot.getLastCompletedAt()).isNull();
        assertThat(bot.getLastFailureAt()).isNotNull();
        bot.tick();
        assertThat(bot.getLastFailureAt()).isNull();
        assertThat(bot.getLastRunStats().totalSent()).isEqualTo(5);
    }

    @Test
    void deliverySuccessResetsFailureStreak() throws Exception {
        var user = user(1);
        var rows = rows();
        when(users.findAllActiveFull()).thenReturn(List.of(user));
        when(parsers.fetchListingsForFilter(user)).thenReturn(rows);
        when(parsers.filterForScheduler(any(), any(), any())).thenReturn(result(rows));
        var uncertain = NotificationService.DeliveryOutcome.UNCERTAIN;
        when(notifications.sendWithOutcome(eq(user), any(), eq(false))).thenReturn(
                uncertain, uncertain, NotificationService.DeliveryOutcome.SENT, uncertain, uncertain);
        var bot = scheduler();
        bot.tick();
        assertThat(bot.getLastRunStats().totalSent()).isOne();
        assertThat(bot.getLastDeliveryOutcomes()).containsEntry(uncertain, 4);
    }

    @Test
    void unresolvedConfirmationBacklogStopsNewWorkUntilDrained() {
        when(notifications.pendingConfirmations()).thenReturn(16, 0);
        var bot = scheduler();
        org.assertj.core.api.Assertions.assertThatThrownBy(bot::tick).hasMessageContaining("backlog");
        verifyNoInteractions(users, parsers);
        bot.tick();
        verify(notifications, times(2)).releaseExpiredReservations();
        assertThat(bot.getLastFailureAt()).isNull();
    }

    @Test
    void wrappedSqlConnectionFailureDoesNotTriggerPersonalReads() throws Exception {
        when(users.findAllActiveFull()).thenReturn(List.of(user(1), user(2)));
        when(parsers.fetchListingsForFilter(any())).thenReturn(rows());
        when(notifications.historyForUsers(anyList(), anyList()))
                .thenThrow(new IllegalStateException(new java.sql.SQLException("connection lost", "08006")));
        var bot = scheduler();
        org.assertj.core.api.Assertions.assertThatThrownBy(bot::tick)
                .isInstanceOf(org.springframework.dao.DataAccessResourceFailureException.class);
        verify(notifications, never()).alreadySentLinks(anyLong(), any());
        assertThat(bot.isRunning()).isFalse();
    }

    @Test
    void interruptionDuringDeliveryPreventsAnotherAttemptAndLeavesThreadInterrupted() throws Exception {
        var user = user(1);
        var rows = rows();
        when(users.findAllActiveFull()).thenReturn(List.of(user));
        when(parsers.fetchListingsForFilter(user)).thenReturn(rows);
        when(parsers.filterForScheduler(any(), any(), any())).thenReturn(result(rows));
        when(notifications.sendWithOutcome(eq(user), any(), eq(false))).thenAnswer(call -> {
            Thread.currentThread().interrupt();
            return NotificationService.DeliveryOutcome.UNCERTAIN;
        });
        var bot = scheduler();
        try {
            org.assertj.core.api.Assertions.assertThatThrownBy(bot::tick).hasMessageContaining("interrupted");
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
        verify(notifications).sendWithOutcome(any(), any(), anyBoolean());
        assertThat(bot.isRunning()).isFalse();
    }

    private SchedulerService scheduler() {
        return new SchedulerService(users, parsers, notifications, premium, offers, 5, 10);
    }

    private static UserFilter user(long id) {
        Region region = new Region(); region.setCode("PRAHA"); region.setTitle("Praha");
        UserFilter user = new UserFilter(); user.setTelegramUserId(id); user.setRegion(region); user.setActive(true);
        return user;
    }

    private static List<ListingDto> rows() {
        return List.of(ListingSourceCountsTest.row("Owner"), ListingSourceCountsTest.row("RealFree|possible-owner"),
                ListingSourceCountsTest.row("DigiReality Owner"), ListingSourceCountsTest.row("Sreality"),
                ListingSourceCountsTest.row("Unknown"));
    }

    private static ParserService.FilterResult result(List<ListingDto> rows) {
        var counts = ListingSourceCounts.from(rows);
        return new ParserService.FilterResult(rows, ParserRunStats.empty().withFilterCounts(counts, counts));
    }
}
