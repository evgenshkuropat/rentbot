package com.yourapp.rentbot.bot;

import com.yourapp.rentbot.domain.PremiumEvent;
import com.yourapp.rentbot.domain.UserFilter;
import com.yourapp.rentbot.i18n.Language;
import com.yourapp.rentbot.repo.*;
import com.yourapp.rentbot.service.PremiumMetricsService;
import com.yourapp.rentbot.service.PremiumViewService;
import com.yourapp.rentbot.ui.Keyboards;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.telegram.telegrambots.meta.api.methods.AnswerCallbackQuery;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageReplyMarkup;
import org.telegram.telegrambots.meta.api.objects.*;
import org.telegram.telegrambots.meta.api.objects.message.Message;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.meta.generics.TelegramClient;
import java.util.Optional;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest(showSql = false, properties = {
        "spring.config.name=repost-test", "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
class PremiumClickTrackingTest {
    @org.springframework.beans.factory.annotation.Autowired PremiumEventRepo events;

    @Test void actualOfferButtonsPersistClickAndOpeningThroughPublicConsumerInEveryLanguage() throws Exception {
        for (var language : Language.values()) {
            check(language, Keyboards.premiumContextualOfferKeyboard(language),
                    "PREMIUM:CONTEXTUAL_OFFER", PremiumEvent.Type.CONTEXTUAL_OFFER_CLICKED, false);
            check(language, Keyboards.freeSearchActionsKeyboard(language),
                    "PREMIUM:SEARCH_INFO", PremiumEvent.Type.SECOND_SEARCH_OFFER_CLICKED, false);
        }
    }

    @Test void expiredAcknowledgementAndUneditableMessageDoNotLoseClick() throws Exception {
        check(Language.UA, Keyboards.premiumContextualOfferKeyboard(Language.UA),
                "PREMIUM:CONTEXTUAL_OFFER", PremiumEvent.Type.CONTEXTUAL_OFFER_CLICKED, true);
    }

    private void check(Language language, InlineKeyboardMarkup keyboard, String expectedData,
                       PremiumEvent.Type clickType, boolean failCosmeticRequests) throws Exception {
        String data = keyboard.getKeyboard().stream().flatMap(java.util.Collection::stream)
                .map(b -> b.getCallbackData()).filter(expectedData::equals).findFirst().orElseThrow();
        var client = mock(TelegramClient.class);
        var users = mock(UserFilterRepo.class);
        events.deleteAll();
        var metrics = new PremiumMetricsService(events, users, mock(PremiumSearchRepo.class));
        var user = new UserFilter(); user.setTelegramUserId(42L); user.setLanguage(language);
        when(users.findFullById(42L)).thenReturn(Optional.of(user));
        when(users.findById(42L)).thenReturn(Optional.of(user));
        if (failCosmeticRequests) {
            when(client.execute(any(AnswerCallbackQuery.class))).thenThrow(new TelegramApiException("query is too old"));
            when(client.execute(any(EditMessageReplyMarkup.class))).thenThrow(new TelegramApiException("message can't be edited"));
        }
        var bot = mock(RentBot.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(bot, "telegramClient", client);
        ReflectionTestUtils.setField(bot, "userFilterRepo", users);
        ReflectionTestUtils.setField(bot, "premiumMetricsService", metrics);
        ReflectionTestUtils.setField(bot, "premiumViewService", new PremiumViewService());
        var message = mock(Message.class);
        when(message.getChatId()).thenReturn(42L);
        when(message.getMessageId()).thenReturn(10);
        var callback = new CallbackQuery();
        callback.setId("click"); callback.setFrom(new User(42L, "Test", false));
        callback.setMessage(message); callback.setData(data);
        var update = new Update(); update.setCallbackQuery(callback);
        bot.consume(update);

        assertThat(events.count()).isEqualTo(2);
        assertThat(events.existsByTelegramUserIdAndType(42L, clickType)).isTrue();
        assertThat(events.existsByTelegramUserIdAndType(42L, PremiumEvent.Type.OPENED)).isTrue();
        if (clickType == PremiumEvent.Type.CONTEXTUAL_OFFER_CLICKED) {
            assertThat(metrics.engagementReport(java.time.Instant.EPOCH)).contains("натиснули 1 (1)");
        }
        var sent = ArgumentCaptor.forClass(SendMessage.class);
        verify(client).execute(sent.capture());
        assertThat(sent.getValue().getParseMode()).isEqualTo("HTML");
        assertThat(sent.getValue().getText()).isEqualTo(new PremiumViewService().paymentIntro(language));
        assertThat(sent.getValue().getReplyMarkup()).isEqualTo(Keyboards.premiumPaymentMethodsKeyboard(language));
    }
}
