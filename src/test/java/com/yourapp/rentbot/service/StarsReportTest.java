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
