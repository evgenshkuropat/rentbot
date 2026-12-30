package com.yourapp.rentbot.service;

import com.yourapp.rentbot.domain.PremiumEvent;
import com.yourapp.rentbot.domain.StarInvoice;
import com.yourapp.rentbot.repo.PremiumEventRepo;
import com.yourapp.rentbot.repo.StarInvoiceRepo;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(showSql = false, properties = {
        "spring.config.name=repost-test", "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
class StarsReportTest {
    @Autowired PremiumEventRepo events;
    @Autowired com.yourapp.rentbot.repo.SentLogRepo sent;

    @Test void confirmedNotificationsUseRollingWindowsAndExcludeReservations() {
        var now = cutoff.plusSeconds(7 * 86400);
        for (int i = 0; i < 6; i++) {
            var row = new com.yourapp.rentbot.domain.SentLog();
            row.setTelegramUserId((long) i);
            row.setListingKey(i == 3 ? "owner:1" : "https://reality.bazos.cz/inzerat/123");
            row.setSentAt(switch (i) {
                case 0 -> cutoff.minusSeconds(1);
                case 1 -> cutoff;
                case 2 -> now.minusSeconds(86400);
                case 3, 4 -> now.minusSeconds(1);
                default -> now;
            });
            if (i == 4) row.setPendingUntil(now.minusSeconds(1));
            sent.save(row);
        }
        var report = new NotificationService(null, sent, null, null, null).sentSourceReport(now);
        assertThat(report).contains("Bazoš — 1 / 2", "Власники бота — 1 / 1", "Усього — 2 / 3", "iDNES — 0 / 0");
    }

    @Test void engagementSeparatesRepeatClicksFromUniqueUsersAndDifferentBanks() {
        var metrics = new PremiumMetricsService(events, null, null);
        metrics.record(42L, PremiumEvent.Type.BANK_PAYPAL);
        metrics.record(42L, PremiumEvent.Type.BANK_PAYPAL);
        metrics.record(42L, PremiumEvent.Type.BANK_REVOLUT);
        metrics.record(44L, PremiumEvent.Type.BANK_REVOLUT);
        metrics.record(45L, PremiumEvent.Type.SHARE_LINK_START);
        assertThat(metrics.engagementReport(Instant.EPOCH)).contains("PayPal — 2 (1)", "Revolut — 2 (2)",
                "Česká spořitelna — 0 (0)", "«Поділитися» — 1 (1)");
    }

    @Autowired StarInvoiceRepo invoices;
    private final Instant cutoff = Instant.parse("2026-12-01T00:00:00Z");

    @Test void countsRepeatPaymentsSeparatelyFromBuyersAndExcludesUnpaidAndOldOrders() {
        assertThat(invoices.paidSince(cutoff)).isEqualTo(new StarInvoiceRepo.PaidTotals(0, 0, 0));
        for (int i = -1; i <= 2; i++) {
            var row = new StarInvoice(42L, 350, cutoff.minusSeconds(60));
            if (i != 2) row.paid("charge" + i, cutoff.plusSeconds(i));
            invoices.save(row);
        }
        assertThat(invoices.paidSince(cutoff)).isEqualTo(new StarInvoiceRepo.PaidTotals(2, 1, 700));
    }

    @Test void reportShowsRepeatedClicksAndUniquePeopleEvenWithoutPayments() {
        for (int i = -1; i <= 1; i++) {
            var event = new PremiumEvent();
            event.setTelegramUserId(42L);
            event.setCreatedAt(cutoff.plusSeconds(i));
            event.setType(PremiumEvent.Type.STARS_CLICKED);
            events.save(event);
        }
        var report = new PremiumMetricsService(events, null, null).starsReport(cutoff, invoices.paidSince(cutoff));
        assertThat(report).contains("Натиснули оплату — 2 (1)", "Рахунок надіслано — 0 (0)", "Оплачено рахунків — 0");
    }
}
