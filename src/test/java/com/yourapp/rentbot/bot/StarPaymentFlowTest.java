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
        var order = inOrder(client, metrics);
        order.verify(client).execute(answer.getAllValues().getFirst());
        order.verify(metrics).record(42L, PremiumEvent.Type.STARS_CHECKOUT_OK);
        order.verify(client).execute(answer.getValue());
        order.verify(metrics).record(42L, PremiumEvent.Type.STARS_CHECKOUT_REJECTED);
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
        verify(metrics).record(42L, PremiumEvent.Type.STARS_CLICKED);
        verify(metrics).record(42L, PremiumEvent.Type.STARS_INVOICE_SENT);
        verify(metrics).record(42L, PremiumEvent.Type.PAYMENT_METHOD_SELECTED);
        verifyNoMoreInteractions(metrics);
        verify(stars, never()).settle(anyLong(), any());
    }

    private Update click(String action) {
        var cb = new CallbackQuery();
        cb.setId("cb");
        cb.setData(action);
        cb.setMessage(message);
        cb.setFrom(from);
        var update = new Update();
        update.setCallbackQuery(cb);
        return update;
    }

    @Test void adminGetsSavedDecisionEvenWhenBuyerCannotReceiveMessages() throws Exception {
        var payments = mock(PremiumPaymentService.class);
        ReflectionTestUtils.setField(bot, "premiumPaymentService", payments);
        ReflectionTestUtils.setField(bot, "adminId", 42L);
        when(payments.approve(81L)).thenReturn(Optional.of(88L));
        when(client.execute(any(SendMessage.class))).thenThrow(
                new org.telegram.telegrambots.meta.exceptions.TelegramApiException("blocked")).thenReturn(message);
        bot.consume(click("PREMIUM:PAYMENT_APPROVE:81"));
        var replies = ArgumentCaptor.forClass(SendMessage.class);
        verify(client, times(2)).execute(replies.capture());
        assertThat(replies.getValue().getChatId()).isEqualTo("42");
        assertThat(replies.getValue().getText()).contains("VS 81", "88", "30", "⚠");
        verify(payments).approve(81L);
    }

    @Test void pendingReviewHidesCheckoutAndDoesNotCountAnotherOpening() throws Exception {
        var payments = mock(PremiumPaymentService.class);
        when(payments.pending(42L)).thenReturn(true);
        ReflectionTestUtils.setField(bot, "premiumPaymentService", payments);
        for (String action : List.of("PREMIUM:REQUEST", "PREMIUM:PAY", "PREMIUM:STARS")) bot.consume(click(action));
        var replies = ArgumentCaptor.forClass(SendMessage.class);
        verify(client, times(3)).execute(replies.capture());
        for (var reply : replies.getAllValues()) {
            assertThat(reply.getText()).isEqualTo(PremiumTransfers.pending(Language.RU));
            assertThat(reply.getReplyMarkup()).isNull();
        }
        verifyNoInteractions(stars, metrics);
    }

    @Test void bankSelectionShowsReferenceAndOnlySubmissionNotifiesAdmin() throws Exception {
        var payments = mock(PremiumPaymentService.class);
        ReflectionTestUtils.setField(bot, "premiumPaymentService", payments);
        ReflectionTestUtils.setField(bot, "adminId", 77L);
        ReflectionTestUtils.setField(bot, "transfers", new PremiumTransfers(true, "", "123/0800", "", "", ""));
        var request = new com.yourapp.rentbot.domain.PremiumPaymentRequest();
        request.setTelegramUserId(42L);
        request.setPaymentMethod("CESKA_SPORITELNA");
        ReflectionTestUtils.setField(request, "id", 81L);
        when(payments.open(42L, "CESKA_SPORITELNA")).thenReturn(Optional.of(request));
        when(payments.submit(42L, 81L)).thenReturn(Optional.of(request));
        bot.consume(click("BANK:METHOD:CESKA_SPORITELNA"));
        verify(metrics).record(42L, PremiumEvent.Type.BANK_CESKA_SPORITELNA);
        verify(client).execute(any(SendMessage.class));
        bot.consume(click("BANK:PAID:81"));
        var messages = ArgumentCaptor.forClass(SendMessage.class);
        verify(client, times(3)).execute(messages.capture());
        assertThat(messages.getAllValues().getFirst().getText()).contains("123/0800", "VS: 81", "99 Kč");
        assertThat(messages.getAllValues().get(1).getChatId()).isEqualTo("77");
        assertThat(messages.getValue().getText()).contains("VS 81");
        verify(payments, never()).approve(anyLong());
        verifyNoInteractions(stars);
    }

    @Test void paymentHelpKeepsPayButtonAndDoesNotStartCheckout() throws Exception {
        var view = new PremiumViewService();
        for (String action : List.of("STARS_HELP", "TERMS", "SUPPORT")) bot.consume(click("PREMIUM:" + action));
        var replies = ArgumentCaptor.forClass(SendMessage.class);
        verify(client, times(3)).execute(replies.capture());
        assertThat(replies.getAllValues()).extracting(SendMessage::getText).containsExactly(
                view.starsHelp(Language.RU), view.terms(Language.RU), view.paymentSupport(Language.RU));
        verify(client, never()).execute(any(org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageReplyMarkup.class));
        verifyNoInteractions(stars, metrics);
    }

    @Test void expiredPremiumSetupRecordsPaymentScreen() {
        ReflectionTestUtils.setField(bot, "premiumService", mock(PremiumService.class));
        bot.consume(click("PREMIUM:SETUP"));
        verify(metrics).record(42L, PremiumEvent.Type.OPENED);
        verifyNoMoreInteractions(metrics);
    }

    @Test void failedIntroKeepsButtonAndCountsOnlyClick() throws Exception {
        when(client.execute(any(SendMessage.class))).thenThrow(new org.telegram.telegrambots.meta.exceptions.TelegramApiException("test"));
        bot.consume(click("PREMIUM:CONTEXTUAL_OFFER"));
        verify(metrics).record(42L, PremiumEvent.Type.CONTEXTUAL_OFFER_CLICKED);
        verifyNoMoreInteractions(metrics);
        verify(client, never()).execute(any(org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageReplyMarkup.class));
    }

    @Test void invoiceFailureRecordsAttemptAndOffersRetryWithoutActivation() throws Exception {
        when(stars.issue(42L, Language.RU)).thenThrow(new IllegalStateException("test"));
        bot.consume(click("PREMIUM:STARS"));
        verify(metrics).record(42L, PremiumEvent.Type.STARS_CLICKED);
        verify(metrics).record(42L, PremiumEvent.Type.STARS_INVOICE_FAILED);
        verifyNoMoreInteractions(metrics);
        verify(client).execute(any(SendMessage.class));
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
