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
    private final AtomicLong now = new AtomicLong(Instant.parse("2026-12-01T10:00:00Z").toEpochMilli());

    private NotificationService service() {
        var cache = mock(ListingCacheService.class);
        when(cache.put(any())).thenReturn("token");
        return new NotificationService(mock(TelegramClient.class), history, null, cache, null, now::get);
    }

    private ListingDto flat(String id, int price, String address, String title) {
        return new ListingDto(title, price, "https://example.test/" + id, "2+kk",
                address, "", id.equals("a") ? "Sreality" : "Bezrealitky", null);
    }

    @Test void newLinkIsSuppressedOnlyForItsRecipientAndWithinWindow() {
        var user = new UserFilter();
        user.setActive(true);
        user.setTelegramUserId(101L);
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
        assertThat(next.sendWithOutcome(user, repost, false)).isEqualTo(NotificationService.DeliveryOutcome.ALREADY_SENT);
        assertThat(history.countByTelegramUserId(101L)).isOne();
        now.incrementAndGet();
        assertThat(next.alreadySentLinks(101L, rows)).containsExactly(original.link());
        assertThat(next.sendIfNotSent(user, repost)).isTrue();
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
