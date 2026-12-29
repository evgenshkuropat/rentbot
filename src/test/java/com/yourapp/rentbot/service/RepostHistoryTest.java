package com.yourapp.rentbot.service;

import com.yourapp.rentbot.domain.SentLog;
import com.yourapp.rentbot.domain.UserFilter;
import com.yourapp.rentbot.repo.SentLogRepo;
import com.yourapp.rentbot.service.dto.ListingDto;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.telegram.telegrambots.meta.generics.TelegramClient;

import java.time.Instant;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@DataJpaTest(showSql = false, properties = {
        "spring.config.name=repost-test", "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
class RepostHistoryTest {
    @Autowired SentLogRepo history;
    @Autowired jakarta.persistence.EntityManager em;

    private java.util.concurrent.atomic.AtomicInteger statementCount() {
        var count = new java.util.concurrent.atomic.AtomicInteger();
        em.unwrap(org.hibernate.Session.class).addEventListeners(new org.hibernate.BaseSessionEventListener() {
            @Override public void jdbcPrepareStatementStart() { count.incrementAndGet(); }
        });
        return count;
    }

    @Test void detachedReservationIsConfirmedInOneStatementAndOnlyOnce() {
        var row = new SentLog();
        row.setTelegramUserId(123L);
        row.setListingKey("flat");
        Instant at = Instant.ofEpochMilli(now.get());
        row.setPendingUntil(at.plusSeconds(1800));
        history.saveAndFlush(row);
        em.clear();
        var count = statementCount();
        assertThat(history.confirmDelivery(row.getId(), at)).isOne();
        assertThat(count.get()).isOne();
        assertThat(history.confirmDelivery(row.getId(), at.plusSeconds(30))).isZero();
        var result = history.findById(row.getId()).orElseThrow();
        assertThat(result.getSentAt()).isEqualTo(at);
        assertThat(result.getPendingUntil()).isNull();
    }

    @Test void livePremiumCheckLoadsBothRegionsInOneStatement() {
        var search = new com.yourapp.rentbot.domain.PremiumSearch();
        search.setTelegramUserId(123L);
        search.setActive(true);
        var region = new com.yourapp.rentbot.domain.Region();
        region.setCode("PRAHA");
        region.setTitle("Praha");
        em.persist(region);
        var group = new com.yourapp.rentbot.domain.RegionGroup();
        group.setRegion(region);
        group.setCode("PRAHA_ALL");
        group.setTitle("All");
        em.persist(group);
        search.setRegion(region);
        search.setRegionGroup(group);
        searches.saveAndFlush(search);
        em.clear();
        var count = statementCount();
        var current = searches.findByTelegramUserIdAndActiveTrue(123L).orElseThrow();
        assertThat(current.getRegion().getCode()).isEqualTo("PRAHA");
        assertThat(current.getRegionGroup().getCode()).isEqualTo("PRAHA_ALL");
        assertThat(count.get()).isOne();
    }
    @Autowired com.yourapp.rentbot.repo.UserFilterRepo users;
    @Autowired com.yourapp.rentbot.repo.PremiumSearchRepo searches;

    @Test void premiumOnlyBatchRequiresCurrentSubscriptionAndEnabledSecondSearch() {
        Instant at = Instant.parse("2026-12-01T10:00:00Z");
        for (long id = 1; id <= 4; id++) {
            var user = new UserFilter();
            user.setTelegramUserId(id);
            user.setActive(id == 2);
            user.setPremiumUntil(id == 3 ? at : at.plusSeconds(60));
            users.save(user);
            var search = new com.yourapp.rentbot.domain.PremiumSearch();
            search.setTelegramUserId(id);
            search.setActive(id != 4);
            searches.save(search);
        }
        assertThat(users.findPremiumOnlyFull(at)).extracting(UserFilter::getTelegramUserId).containsExactly(1L);
        assertThat(searches.findByActiveTrue()).hasSize(3);
    }

    @Test void blockingBotStopsPremiumOnlyDeliveryWithoutRemovingPaidTermOrSettings() {
        var at = Instant.parse("2026-12-01T10:00:00Z");
        var user = new UserFilter();
        user.setTelegramUserId(55L);
        user.setActive(false);
        user.setPremiumUntil(at.plusSeconds(600));
        users.save(user);
        var search = new com.yourapp.rentbot.domain.PremiumSearch();
        search.setTelegramUserId(55L);
        search.setActive(true);
        search.setLayout("2");
        searches.save(search);
        assertThat(users.findPremiumOnlyFull(at)).hasSize(1);
        users.disableUnreachableSearches(55L, at);
        assertThat(users.findPremiumOnlyFull(at)).isEmpty();
        assertThat(searches.findByActiveTrue()).isEmpty();
        assertThat(searches.findByTelegramUserId(55L).orElseThrow().getLayout()).isEqualTo("2");
        assertThat(users.findById(55L).orElseThrow().getPremiumUntil()).isEqualTo(at.plusSeconds(600));
    }

    private final AtomicLong now = new AtomicLong(Instant.parse("2026-12-01T10:00:00Z").toEpochMilli());

    @Test void cleanupDeletesOldestConfirmedRowsInBatchesAndKeepsBoundaryAndPending() {
        Instant cutoff = Instant.ofEpochMilli(now.get());
        for (int offset : List.of(-4, -3, -2, -1, 0, 1)) {
            var row = new SentLog();
            row.setTelegramUserId(101L);
            row.setListingKey("key" + offset);
            row.setSentAt(cutoff.plusSeconds(offset));
            if (offset == -4) row.setPendingUntil(cutoff.plusSeconds(1800));
            history.saveAndFlush(row);
        }
        assertThat(history.deleteExpiredBatch(cutoff, 2)).isEqualTo(2);
        assertThat(history.findAll()).extracting(SentLog::getListingKey)
                .containsExactlyInAnyOrder("key-4", "key-1", "key0", "key1");
        assertThat(history.deleteExpiredBatch(cutoff, 2)).isEqualTo(1);
        assertThat(history.deleteExpiredBatch(cutoff, 2)).isZero();
        assertThat(history.findAll()).extracting(SentLog::getListingKey)
                .containsExactlyInAnyOrder("key-4", "key0", "key1");
    }

    private NotificationService service() {
        var cache = mock(ListingCacheService.class);
        when(cache.put(any())).thenReturn("token");
        return new NotificationService(mock(TelegramClient.class), history, users, cache, null, now::get);
    }

    private ListingDto flat(String id, int price, String address, String title) {
        return new ListingDto(title, price, "https://example.test/" + id, "2+kk",
                address, "", id.equals("a") ? "Sreality" : "Bezrealitky", null);
    }

    @Test void newLinkIsSuppressedOnlyForItsRecipientAndWithinWindow() {
        var user = new UserFilter();
        user.setActive(true);
        user.setTelegramUserId(101L);
        users.save(user);
        var original = flat("a", 15000, "Praha, Dlouhá 12", "Byt 50 m²");
        var repost = flat("b", 15000, "Dlouha 12, Praha", "Pronájem 50.0 m2");
        assertThat(service().sendIfNotSent(user, original)).isTrue();
        var next = service();
        now.addAndGet(Duration.ofDays(7).toMillis());
        var rows = List.of(original, repost,
                flat("cheaper", 14000, original.locality(), original.title()),
                flat("other", 15000, "Praha, Dlouhá 14", original.title()),
                flat("floor", 15000, original.locality(), "Byt 50 m², 3. patro"),
                flat("unknown", 15000, "Praha", original.title()));
        assertThat(next.alreadySentLinks(101L, rows)).containsExactlyInAnyOrder(original.link(), repost.link());
        assertThat(next.alreadySentLinks(102L, rows)).isEmpty();
        var grouped = next.historyForUsers(List.of(101L, 102L), rows);
        assertThat(grouped).containsOnlyKeys(101L);
        assertThat(grouped.get(101L)).containsExactlyInAnyOrder(original.link(), repost.link());
        var exactOnly = flat("a", 15000, "", "Flat");
        assertThat(next.historyForUsers(List.of(101L, 102L), List.of(exactOnly)))
                .containsExactlyEntriesOf(java.util.Map.of(101L, java.util.Set.of(original.link())));
        assertThat(next.sendWithOutcome(user, repost, false)).isEqualTo(NotificationService.DeliveryOutcome.ALREADY_SENT);
        assertThat(history.countByTelegramUserIdAndPendingUntilIsNull(101L)).isOne();
        now.incrementAndGet();
        assertThat(next.alreadySentLinks(101L, rows)).containsExactly(original.link());
        assertThat(next.sendIfNotSent(user, repost)).isTrue();
    }

    @Test void districtVariantsRespectHistoryAndPriceForEachRecipient() {
        var user = new UserFilter();
        user.setActive(true);
        user.setTelegramUserId(101L);
        users.save(user);
        var original = flat("a", 15000, "Praha 10, Dlouhá 12", "Byt 2+kk 50 m²");
        assertThat(service().sendIfNotSent(user, original)).isTrue();
        var repost = flat("b", 15000, "Dlouha 12, Praha-10", "Byt 2kk 50.0 m2");
        var cheaper = flat("c", 14000, repost.locality(), repost.title());
        var changedSameLink = flat("a", 14000, original.locality(), original.title());
        var differentUnit = flat("d", 15000, original.locality(), "Byt 50 m², č. bytu 3");
        var matches = service().historyForUsers(List.of(101L, 102L),
                List.of(repost, cheaper, changedSameLink, differentUnit));
        assertThat(matches).containsOnlyKeys(101L);
        assertThat(matches.get(101L)).containsExactlyInAnyOrder(repost.link(), changedSameLink.link());
    }

    @Test void cleanupProtectsAcceptedDeliveriesWhileReleasingOtherExpiredReservations() {
        var at = Instant.ofEpochMilli(now.get());
        var ids = new java.util.ArrayList<Long>();
        for (String key : List.of("accepted", "uncertain")) {
            var row = new SentLog();
            row.setTelegramUserId(123L);
            row.setListingKey(key);
            row.setPendingUntil(at);
            ids.add(history.saveAndFlush(row).getId());
        }
        assertThat(history.releaseExpiredExcept(at, List.of(ids.getFirst()))).isOne();
        em.clear();
        assertThat(history.existsById(ids.getLast())).isFalse();
        assertThat(history.confirmDelivery(ids.getFirst(), at)).isOne();
        assertThat(history.releaseExpired(at)).isZero();
    }

    @Test void interruptedDeliverySurvivesRestartWithoutBeingCountedAsSuccess() {
        var user = new UserFilter();
        user.setActive(true);
        user.setTelegramUserId(101L);
        users.save(user);
        var row = flat("a", 15000, "Praha, Dlouhá 12", "Byt 50 m²");
        var pending = new SentLog();
        pending.setTelegramUserId(101L);
        pending.setListingKey(row.link());
        pending.setFlatFingerprint(ListingIdentity.fingerprint(row));
        pending.setSentAt(Instant.ofEpochMilli(now.get()));
        pending.setPendingUntil(pending.getSentAt().plusSeconds(1800));
        history.saveAndFlush(pending);
        assertThat(history.countByTelegramUserIdAndPendingUntilIsNull(101L)).isZero();
        assertThat(history.countBySentAtAfterAndPendingUntilIsNull(Instant.EPOCH)).isZero();
        assertThat(history.findTop8ByTelegramUserIdAndPendingUntilIsNullOrderBySentAtDesc(101L)).isEmpty();
        var restarted = service();
        now.addAndGet(1_799_999);
        restarted.releaseExpiredReservations();
        assertThat(restarted.sendWithOutcome(user, row, false)).isEqualTo(NotificationService.DeliveryOutcome.ALREADY_SENT);
        now.incrementAndGet();
        restarted.releaseExpiredReservations();
        assertThat(restarted.sendIfNotSent(user, row)).isTrue();
        assertThat(history.countByTelegramUserIdAndPendingUntilIsNull(101L)).isOne();
    }

    @Test void repostWithEquivalentUnitAndFloorDoesNotHideItsNeighbour() {
        var user = new UserFilter();
        user.setActive(true);
        user.setTelegramUserId(101L);
        users.save(user);
        var original = flat("a", 15000, "Praha, Dlouhá 12", "Byt č. A12, 50 m², 2. patro");
        assertThat(service().sendIfNotSent(user, original)).isTrue();
        var copy = flat("b", 15000, "Dlouha 12, Praha", "Patro: 2, číslo bytu A12, 50 m2");
        var neighbour = flat("c", 15000, original.locality(), "Byt č. B12, 50 m², 2. patro");
        var cheaper = flat("d", 14000, original.locality(), original.title());
        var changed = flat("a", 14000, original.locality(), original.title());
        assertThat(service().alreadySentLinks(101L, List.of(copy, neighbour, cheaper, changed)))
                .containsExactlyInAnyOrder(copy.link(), changed.link());
    }

    @Test void legacyRowsStillMatchOnlyTheirOwnLink() {
        var original = flat("a", 15000, "Praha, Dlouhá 12", "Byt 50 m²");
        var legacy = new SentLog();
        legacy.setTelegramUserId(101L);
        legacy.setListingKey(original.link());
        legacy.setSentAt(Instant.ofEpochMilli(now.get()));
        history.saveAndFlush(legacy);
        var repost = flat("b", 15000, original.locality(), original.title());
        assertThat(service().alreadySentLinks(101L, List.of(original, repost))).containsExactly(original.link());
    }
}
