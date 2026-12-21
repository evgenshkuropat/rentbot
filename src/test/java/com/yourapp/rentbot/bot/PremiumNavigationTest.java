package com.yourapp.rentbot.bot;

import com.yourapp.rentbot.domain.PremiumEvent;
import com.yourapp.rentbot.domain.UserFilter;
import com.yourapp.rentbot.flow.FlowService;
import com.yourapp.rentbot.i18n.Language;
import com.yourapp.rentbot.repo.UserFilterRepo;
import com.yourapp.rentbot.service.PremiumMetricsService;
import com.yourapp.rentbot.service.PremiumService;
import com.yourapp.rentbot.service.PremiumViewService;
import com.yourapp.rentbot.ui.Keyboards;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;
import org.telegram.telegrambots.meta.api.objects.message.Message;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.generics.TelegramClient;
import java.util.Optional;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class PremiumNavigationTest {
    @Test void stoppingSearchDoesNotDependOnAnsweringFeedbackAndDoesNotAskTwice() throws Exception {
        var bot = mock(RentBot.class, CALLS_REAL_METHODS);
        var client = mock(TelegramClient.class);
        var repo = mock(UserFilterRepo.class);
        var flow = mock(FlowService.class);
        var messages = mock(com.yourapp.rentbot.i18n.MessageService.class);
        var feedback = mock(com.yourapp.rentbot.service.SearchStopFeedbackService.class);
        var user = new UserFilter(); user.setTelegramUserId(42L); user.setLanguage(Language.RU); user.setActive(true);
        when(repo.findFullById(42L)).thenReturn(Optional.of(user));
        when(repo.findById(42L)).thenReturn(Optional.of(user));
        when(flow.pretty(user, Language.RU)).thenReturn("Filter");
        when(feedback.create(42L)).thenReturn(7L);
        when(feedback.question(Language.RU)).thenReturn("Why stop?");
        ReflectionTestUtils.setField(bot, "telegramClient", client);
        ReflectionTestUtils.setField(bot, "userFilterRepo", repo);
        ReflectionTestUtils.setField(bot, "flowService", flow);
        ReflectionTestUtils.setField(bot, "messageService", messages);
        ReflectionTestUtils.setField(bot, "filterEditMode", new java.util.HashMap<>());
        ReflectionTestUtils.setField(bot, "searchStopFeedbackService", feedback);
        var callback = mock(CallbackQuery.class);
        var message = mock(Message.class);
        when(message.getChatId()).thenReturn(42L);
        when(callback.getMessage()).thenReturn(message);
        when(callback.getFrom()).thenReturn(new User(42L, "Test", false));
        when(callback.getId()).thenReturn("callback");
        when(callback.getData()).thenReturn("STOP:CONFIRM");
        var update = new Update(); update.setCallbackQuery(callback);
        ReflectionTestUtils.invokeMethod(bot, "onCallback", update);
        assertThat(user.isActive()).isFalse();
        verify(flow).save(user);
        verify(feedback).create(42L);
        verify(feedback, never()).answer(anyLong(), anyString());
        ReflectionTestUtils.invokeMethod(bot, "onCallback", update);
        verify(feedback, times(1)).create(42L);
    }

    @Test void oldRaiffeisenPaidButtonStillSubmitsRecognizedMethod() throws Exception {
        var bot = mock(RentBot.class, CALLS_REAL_METHODS);
        var client = mock(TelegramClient.class);
        var metrics = mock(PremiumMetricsService.class);
        var payments = mock(com.yourapp.rentbot.service.PremiumPaymentService.class);
        var repo = mock(UserFilterRepo.class);
        var user = new UserFilter(); user.setTelegramUserId(42L); user.setLanguage(Language.RU);
        when(repo.findFullById(42L)).thenReturn(Optional.of(user));
        when(repo.findById(42L)).thenReturn(Optional.of(user));
        var request = new com.yourapp.rentbot.domain.PremiumPaymentRequest();
        ReflectionTestUtils.setField(request, "id", 5L);
        when(payments.submit(42L, "RAIFFEISEN")).thenReturn(request);
        ReflectionTestUtils.setField(bot, "telegramClient", client);
        ReflectionTestUtils.setField(bot, "premiumMetricsService", metrics);
        ReflectionTestUtils.setField(bot, "premiumPaymentService", payments);
        ReflectionTestUtils.setField(bot, "premiumViewService", new PremiumViewService());
        ReflectionTestUtils.setField(bot, "userFilterRepo", repo);
        var callback = mock(CallbackQuery.class);
        var message = mock(Message.class);
        when(message.getChatId()).thenReturn(42L);
        when(callback.getMessage()).thenReturn(message);
        when(callback.getFrom()).thenReturn(new User(42L, "Test", false));
        when(callback.getId()).thenReturn("callback");
        when(callback.getData()).thenReturn("PREMIUM:PAID:RAIFFEISENBANK");
        var update = new Update(); update.setCallbackQuery(callback);
        ReflectionTestUtils.invokeMethod(bot, "onCallback", update);
        verify(payments).submit(42L, "RAIFFEISEN");
        verify(metrics).record(42L, PremiumEvent.Type.REQUEST_SUBMITTED);
    }

    @Test void freeSearchKeyboardRetainsActionsAndExplainsSecondSearchInEveryLanguage() {
        for (Language lang : Language.values()) {
            var keyboard = Keyboards.freeSearchActionsKeyboard(lang);
            var actions = keyboard.getKeyboard().stream().flatMap(row -> row.stream()).map(button -> button.getCallbackData()).toList();
            assertThat(actions).containsExactly("CONFIRM:RESET", "MENU:STOP", "EDIT:FILTER", "PREMIUM:SEARCH_INFO");
            assertThat(new PremiumViewService().secondSearchHint(lang)).isNotBlank().contains("Premium");
            assertThat(Keyboards.filterActionsKeyboard(lang).getKeyboard()).hasSize(2);
        }
    }

    @Test void freeSearchScreenShowsHintButPremiumScreenKeepsSearchManagement() throws Exception {
        var bot = mock(RentBot.class, CALLS_REAL_METHODS);
        var client = mock(TelegramClient.class);
        var premium = mock(PremiumService.class);
        var flow = mock(FlowService.class);
        var metrics = mock(PremiumMetricsService.class);
        ReflectionTestUtils.setField(bot, "premiumMetricsService", metrics);
        var user = new UserFilter(); user.setTelegramUserId(42L);
        when(flow.pretty(user, Language.RU)).thenReturn("Current filter");
        ReflectionTestUtils.setField(bot, "telegramClient", client);
        ReflectionTestUtils.setField(bot, "premiumService", premium);
        ReflectionTestUtils.setField(bot, "flowService", flow);
        ReflectionTestUtils.setField(bot, "premiumViewService", new PremiumViewService());
        ReflectionTestUtils.invokeMethod(bot, "showSearches", 42L, user, Language.RU);
        var captor = org.mockito.ArgumentCaptor.forClass(SendMessage.class);
        verify(client).execute(captor.capture());
        assertThat(captor.getValue().getText()).contains("Current filter", "Premium");
        assertThat(((InlineKeyboardMarkup) captor.getValue().getReplyMarkup()).getKeyboard()).hasSize(3);
        verify(metrics).record(42L, PremiumEvent.Type.SECOND_SEARCH_OFFER_SHOWN);
        clearInvocations(client, metrics);
        when(premium.isActive(user)).thenReturn(true);
        ReflectionTestUtils.invokeMethod(bot, "showSearches", 42L, user, Language.RU);
        verify(client).execute(captor.capture());
        assertThat(((InlineKeyboardMarkup) captor.getValue().getReplyMarkup()).getKeyboard()).hasSize(2);
        verifyNoInteractions(metrics);
    }

    @Test void unsuccessfulScreenDeliveryDoesNotRecordAnImpression() throws Exception {
        var bot = mock(RentBot.class, CALLS_REAL_METHODS);
        var client = mock(TelegramClient.class);
        var metrics = mock(PremiumMetricsService.class);
        var flow = mock(FlowService.class);
        var user = new UserFilter(); user.setTelegramUserId(42L);
        ReflectionTestUtils.setField(bot, "telegramClient", client);
        ReflectionTestUtils.setField(bot, "premiumMetricsService", metrics);
        ReflectionTestUtils.setField(bot, "premiumService", mock(PremiumService.class));
        ReflectionTestUtils.setField(bot, "premiumViewService", new PremiumViewService());
        ReflectionTestUtils.setField(bot, "flowService", flow);
        when(flow.pretty(user, Language.RU)).thenReturn("Filter");
        when(client.execute(any(SendMessage.class))).thenThrow(new org.telegram.telegrambots.meta.exceptions.TelegramApiException("Failed"));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(bot, "showSearches", 42L, user, Language.RU));
        verifyNoInteractions(metrics);
    }

    @Test void everyPremiumEntryRecordsOneOpeningAndOnlyContextualButtonRecordsItsClick() throws Exception {
        for (String action : new String[]{"PREMIUM:REQUEST", "PREMIUM:PAY", "PREMIUM:SEARCH_INFO", "PREMIUM:CONTEXTUAL_OFFER"}) {
            var bot = mock(RentBot.class, CALLS_REAL_METHODS);
            var client = mock(TelegramClient.class);
            var metrics = mock(PremiumMetricsService.class);
            var repo = mock(UserFilterRepo.class);
            var user = new UserFilter(); user.setTelegramUserId(42L); user.setLanguage(Language.RU);
            when(repo.findFullById(42L)).thenReturn(Optional.of(user));
            when(repo.findById(42L)).thenReturn(Optional.of(user));
            ReflectionTestUtils.setField(bot, "telegramClient", client);
            ReflectionTestUtils.setField(bot, "premiumMetricsService", metrics);
            ReflectionTestUtils.setField(bot, "premiumViewService", new PremiumViewService());
            ReflectionTestUtils.setField(bot, "userFilterRepo", repo);
            var callback = mock(CallbackQuery.class);
            var message = mock(Message.class);
            when(message.getChatId()).thenReturn(42L);
            when(callback.getMessage()).thenReturn(message);
            when(callback.getFrom()).thenReturn(new User(42L, "Test", false));
            when(callback.getId()).thenReturn("callback");
            when(callback.getData()).thenReturn(action);
            var update = new Update(); update.setCallbackQuery(callback);
            ReflectionTestUtils.invokeMethod(bot, "onCallback", update);
            verify(metrics, times(1)).record(42L, PremiumEvent.Type.OPENED);
            verify(metrics, times(action.equals("PREMIUM:SEARCH_INFO") ? 1 : 0))
                    .record(42L, PremiumEvent.Type.SECOND_SEARCH_OFFER_CLICKED);
            verify(metrics, times(action.equals("PREMIUM:CONTEXTUAL_OFFER") ? 1 : 0))
                    .record(42L, PremiumEvent.Type.CONTEXTUAL_OFFER_CLICKED);
        }
    }
}
