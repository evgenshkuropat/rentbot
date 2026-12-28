package com.yourapp.rentbot.bot;

import com.yourapp.rentbot.domain.PremiumEvent;
import com.yourapp.rentbot.domain.UserFilter;
import com.yourapp.rentbot.i18n.Language;
import com.yourapp.rentbot.repo.UserFilterRepo;
import com.yourapp.rentbot.service.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.telegram.telegrambots.meta.api.methods.AnswerPreCheckoutQuery;
import org.telegram.telegrambots.meta.api.methods.invoices.SendInvoice;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.*;
import org.telegram.telegrambots.meta.api.objects.message.Message;
import org.telegram.telegrambots.meta.api.objects.payments.*;
import org.telegram.telegrambots.meta.generics.TelegramClient;

import java.util.List;
import java.util.Optional;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class StarPaymentFlowTest {
    private final RentBot bot = mock(RentBot.class, CALLS_REAL_METHODS);
    private final TelegramClient client = mock(TelegramClient.class);
    private final StarPaymentService stars = mock(StarPaymentService.class);
    private final PremiumMetricsService metrics = mock(PremiumMetricsService.class);
    private final Message message = mock(Message.class);
    private final User from = new User(42L, "Test", false);

    @BeforeEach void setup() {
        var users = mock(UserFilterRepo.class);
        var user = new UserFilter();
        user.setLanguage(Language.RU);
        when(users.findFullById(42L)).thenReturn(Optional.of(user));
        when(users.findById(42L)).thenReturn(Optional.of(user));
        when(message.getFrom()).thenReturn(from);
        when(message.getChatId()).thenReturn(42L);
        ReflectionTestUtils.setField(bot, "telegramClient", client);
        ReflectionTestUtils.setField(bot, "userFilterRepo", users);
        ReflectionTestUtils.setField(bot, "premiumViewService", new PremiumViewService());
        ReflectionTestUtils.setField(bot, "premiumMetricsService", metrics);
        ReflectionTestUtils.setField(bot, "starPayments", stars);
    }

    @Test void checkoutIsAnsweredDirectlyAndFailsClosedOnDatabaseFailure() throws Exception {
        var query = new PreCheckoutQuery();
        query.setId("checkout");
        query.setFrom(from);
        var update = new Update();
        update.setPreCheckoutQuery(query);
        when(stars.accepts(query)).thenReturn(true).thenThrow(new IllegalStateException("test failure"));
        bot.consume(List.of(update, update));
        var answer = ArgumentCaptor.forClass(AnswerPreCheckoutQuery.class);
        verify(client, times(2)).execute(answer.capture());
        assertThat(answer.getAllValues().getFirst().getOk()).isTrue();
        assertThat(answer.getValue().getOk()).isFalse();
        assertThat(answer.getValue().getErrorMessage()).isNotBlank();
        verifyNoInteractions(metrics);
    }

    @Test void starsButtonSendsInvoiceWithoutGrantingAccess() throws Exception {
        var invoice = mock(SendInvoice.class);
        when(stars.issue(42L, Language.RU)).thenReturn(invoice);
        var cb = new CallbackQuery();
        cb.setId("cb");
        cb.setData("PREMIUM:STARS");
        cb.setMessage(message);
        cb.setFrom(from);
        var update = new Update();
        update.setCallbackQuery(cb);
        bot.consume(update);
        verify(client).execute(invoice);
        verify(metrics).record(42L, PremiumEvent.Type.PAYMENT_METHOD_SELECTED);
        verifyNoMoreInteractions(metrics);
        verify(stars, never()).settle(anyLong(), any());
    }

    @Test void repeatReceiptDoesNotDuplicateApprovalOrConfirmation() throws Exception {
        var receipt = mock(SuccessfulPayment.class);
        when(message.hasSuccessfulPayment()).thenReturn(true);
        when(message.getSuccessfulPayment()).thenReturn(receipt);
        when(stars.settle(42L, receipt)).thenReturn(true, false);
        var update = new Update();
        update.setMessage(message);
        bot.consume(update);
        bot.consume(update);
        verify(metrics).record(42L, PremiumEvent.Type.APPROVED);
        verify(client).execute(any(SendMessage.class));
    }
}
