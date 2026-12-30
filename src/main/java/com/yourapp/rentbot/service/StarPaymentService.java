package com.yourapp.rentbot.service;

import com.yourapp.rentbot.domain.StarInvoice;
import com.yourapp.rentbot.i18n.Language;
import com.yourapp.rentbot.repo.StarInvoiceRepo;
import com.yourapp.rentbot.repo.UserFilterRepo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.telegram.telegrambots.meta.api.methods.invoices.SendInvoice;
import org.telegram.telegrambots.meta.api.objects.payments.LabeledPrice;
import org.telegram.telegrambots.meta.api.objects.payments.PreCheckoutQuery;
import org.telegram.telegrambots.meta.api.objects.payments.SuccessfulPayment;

import java.time.Instant;
import java.time.Duration;
import java.util.List;

@Service
public class StarPaymentService {
    private final StarInvoiceRepo invoices;
    private final UserFilterRepo users;
    private final PremiumService premium;
    private final PremiumViewService view;

    public StarPaymentService(StarInvoiceRepo invoices, UserFilterRepo users, PremiumService premium, PremiumViewService view) {
        this.invoices = invoices;
        this.users = users;
        this.premium = premium;
        this.view = view;
    }

    public SendInvoice issue(long userId, Language language) {
        var order = invoices.save(new StarInvoice(userId, PremiumViewService.STARS, Instant.now()));
        return SendInvoice.builder().chatId(Long.toString(userId)).title("Zhytlo CZ Premium")
                .description(view.invoiceDescription(language)).payload(order.getPayload())
                .currency("XTR").providerToken("").startParameter("premium")
                .price(LabeledPrice.builder().label("Premium").amount(order.getStars()).build()).build();
    }

    private boolean matches(StarInvoice order, long userId, String currency, Integer amount) {
        return order.getTelegramUserId() == userId && "XTR".equals(currency)
                && Integer.valueOf(order.getStars()).equals(amount);
    }

    @Transactional(readOnly = true, timeout = 5)
    public boolean accepts(PreCheckoutQuery query) {
        if (query.getInvoicePayload() == null || query.getFrom() == null) return false;
        long userId = query.getFrom().getId();
        return invoices.findById(query.getInvoicePayload())
                .filter(row -> matches(row, userId, query.getCurrency(), query.getTotalAmount()))
                .filter(row -> row.getPaidAt() == null && row.getStars() == PremiumViewService.STARS)
                .filter(row -> row.getCreatedAt().plus(Duration.ofHours(24)).isAfter(Instant.now()))
                .filter(row -> users.canCheckoutStars(userId, row.getCreatedAt(),
                        com.yourapp.rentbot.domain.PremiumPaymentRequest.Status.PENDING))
                .isPresent();
    }

    // Honor the price captured at checkout even if the notification arrives after a price change.
    @Transactional
    public boolean settle(long userId, SuccessfulPayment payment) {
        String charge = payment.getTelegramPaymentChargeId();
        if (charge == null || charge.isBlank() || payment.getInvoicePayload() == null)
            throw new IllegalArgumentException("Incomplete Stars payment");
        var order = invoices.findByPayload(payment.getInvoicePayload())
                .filter(row -> matches(row, userId, payment.getCurrency(), payment.getTotalAmount()))
                .orElseThrow(() -> new IllegalArgumentException("Stars invoice mismatch"));
        if (charge.equals(order.getChargeId())) return false;
        if (order.getPaidAt() != null) throw new IllegalStateException("Different charge for settled invoice");
        var user = users.lockForPayment(userId).orElseThrow();
        order.paid(charge, Instant.now());
        invoices.saveAndFlush(order);
        premium.activate(user, 30);
        return true;
    }

    public StarInvoiceRepo.PaidTotals paidSince(Instant cutoff) {
        return invoices.paidSince(cutoff);
    }

    public List<StarInvoice> recent() {
        return invoices.findTop10ByPaidAtIsNotNullOrderByPaidAtDesc();
    }
}
