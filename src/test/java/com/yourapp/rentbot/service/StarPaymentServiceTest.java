package com.yourapp.rentbot.service;

import com.yourapp.rentbot.domain.StarInvoice;
import com.yourapp.rentbot.domain.UserFilter;
import com.yourapp.rentbot.i18n.Language;
import com.yourapp.rentbot.repo.*;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.telegram.telegrambots.meta.api.objects.User;
import org.telegram.telegrambots.meta.api.objects.payments.PreCheckoutQuery;
import org.telegram.telegrambots.meta.api.objects.payments.SuccessfulPayment;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class StarPaymentServiceTest {
    private final StarInvoiceRepo invoices = mock(StarInvoiceRepo.class);
    private final UserFilterRepo users = mock(UserFilterRepo.class);
    private final PremiumService premium = new PremiumService(users, mock(PremiumSearchRepo.class));
    private final StarPaymentService service = new StarPaymentService(invoices, users, premium, new PremiumViewService());
    private final StarInvoice order = new StarInvoice(42L, 350, Instant.now());

    @Test void validSingleChatInvoice() throws Exception {
        when(invoices.save(any())).thenAnswer(call -> {
            StarInvoice row = call.getArgument(0);
            ReflectionTestUtils.setField(row, "payload", "unique-order-id");
            return row;
        });
        for (var lang : Language.values()) {
            var invoice = service.issue(42L, lang);
            invoice.validate();
            assertThat(invoice.getCurrency()).isEqualTo("XTR");
            assertThat(invoice.getProviderToken()).isEmpty();
            assertThat(invoice.getPayload()).isEqualTo("unique-order-id");
            assertThat(invoice.getChatId()).isEqualTo("42");
            assertThat(invoice.getStartParameter()).isNotBlank();
            assertThat(invoice.getPrices()).hasSize(1);
            assertThat(invoice.getPrices().getFirst().getAmount()).isEqualTo(350);
        }
    }

    @Test void checkoutValidatesBuyerPriceCurrencyAndState() {
        var query = new PreCheckoutQuery();
        query.setFrom(new User(42L, "Test", false));
        query.setCurrency("XTR");
        query.setTotalAmount(350);
        query.setInvoicePayload("order");
        when(users.existsById(42L)).thenReturn(true);
        assertThat(service.accepts(query)).isFalse();
        when(invoices.findById("order")).thenReturn(Optional.of(order));
        assertThat(service.accepts(query)).isTrue();
        query.setTotalAmount(349);
        assertThat(service.accepts(query)).isFalse();
        query.setTotalAmount(350);
        query.setCurrency("CZK");
        assertThat(service.accepts(query)).isFalse();
        query.setCurrency("XTR");
        query.setFrom(new User(43L, "Other", false));
        when(users.existsById(43L)).thenReturn(true);
        assertThat(service.accepts(query)).isFalse();
        query.setFrom(new User(42L, "Test", false));
        order.paid("charge", Instant.now());
        assertThat(service.accepts(query)).isFalse();
        when(invoices.findById("order")).thenReturn(Optional.of(
                new StarInvoice(42L, 350, Instant.now().minus(25, ChronoUnit.HOURS))));
        assertThat(service.accepts(query)).isFalse();
        verify(users, never()).save(any());
    }

    private SuccessfulPayment receipt(String charge) {
        return SuccessfulPayment.builder().currency("XTR").totalAmount(350).invoicePayload("order")
                .telegramPaymentChargeId(charge).providerPaymentChargeId("").build();
    }

    @Test void oneChargeExtendsExistingPremiumExactlyOnce() {
        var user = new UserFilter();
        user.setTelegramUserId(42L);
        var end = Instant.now().plus(12, ChronoUnit.DAYS);
        user.setPremiumUntil(end);
        when(invoices.findByPayload("order")).thenReturn(Optional.of(order));
        when(users.lockForPayment(42L)).thenReturn(Optional.of(user));
        assertThat(service.settle(42L, receipt("charge"))).isTrue();
        assertThat(service.settle(42L, receipt("charge"))).isFalse();
        assertThatThrownBy(() -> service.settle(42L, receipt("other"))).isInstanceOf(IllegalStateException.class);
        assertThat(user.getPremiumUntil()).isEqualTo(end.plus(30, ChronoUnit.DAYS));
        assertThat(order.getChargeId()).isEqualTo("charge");
        verify(users).save(user);
        verify(invoices).saveAndFlush(order);
    }

    @Test void invalidReceiptsDoNotActivate() {
        when(invoices.findByPayload("order")).thenReturn(Optional.of(order));
        assertThatThrownBy(() -> service.settle(43L, receipt("charge"))).isInstanceOf(IllegalArgumentException.class);
        var bad = receipt("charge");
        bad.setTotalAmount(1);
        assertThatThrownBy(() -> service.settle(42L, bad)).isInstanceOf(IllegalArgumentException.class);
        assertThat(order.getPaidAt()).isNull();
        verifyNoInteractions(users);
    }
}
