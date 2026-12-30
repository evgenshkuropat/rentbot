package com.yourapp.rentbot.bot;

import com.yourapp.rentbot.domain.UserFilter;
import com.yourapp.rentbot.i18n.Language;
import com.yourapp.rentbot.repo.UserFilterRepo;
import com.yourapp.rentbot.ui.Keyboards;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;
import org.telegram.telegrambots.meta.api.objects.message.Message;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.generics.TelegramClient;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class MenuNavigationTest {
    @Test
    void localizedMoreButtonOpensSecondaryActionsWithoutEditingOwnerDraft() throws Exception {
        var bot = mock(RentBot.class, CALLS_REAL_METHODS);
        var client = mock(TelegramClient.class);
        var repo = mock(UserFilterRepo.class);
        var form = mock(OwnerListingFormHandler.class);
        ReflectionTestUtils.setField(bot, "telegramClient", client);
        ReflectionTestUtils.setField(bot, "userFilterRepo", repo);
        ReflectionTestUtils.setField(bot, "ownerListingFormHandler", form);

        for (Language lang : Language.values()) {
            long userId = 42L + lang.ordinal();
            var user = new UserFilter();
            user.setLanguage(lang);
            when(repo.findById(userId)).thenReturn(Optional.of(user));

            var keyboard = Keyboards.persistentNavKeyboard(lang);
            assertThat(keyboard.getKeyboard()).hasSize(2).allSatisfy(row -> assertThat(row).hasSize(2));
            var message = mock(Message.class);
            when(message.getFrom()).thenReturn(new User(userId, "Test", false));
            when(message.getChatId()).thenReturn(userId);
            when(message.getText()).thenReturn(keyboard.getKeyboard().get(1).get(1).getText());
            var update = new Update();
            update.setMessage(message);

            ReflectionTestUtils.invokeMethod(bot, "onText", update);
        }

        var sent = ArgumentCaptor.forClass(SendMessage.class);
        verify(client, times(Language.values().length)).execute(sent.capture());
        assertThat(sent.getAllValues()).allSatisfy(message -> {
            var keyboard = (InlineKeyboardMarkup) message.getReplyMarkup();
            var link = keyboard.getKeyboard().getLast().getFirst().getUrl();
            assertThat(java.net.URLDecoder.decode(link, java.nio.charset.StandardCharsets.UTF_8))
                    .startsWith("https://t.me/share/url?url=https://t.me/zhytloCZ_bot?start=share&text=");
            assertThat(keyboard.getKeyboard().stream().flatMap(row -> row.stream()).map(button -> button.getCallbackData()).filter(java.util.Objects::nonNull))
                    .containsExactly("MENU:ADD_LISTING", "MENU:PREMIUM", "MENU:SERVICES", "MENU:LANGUAGE", "MENU:SUPPORT");
        });
        verifyNoInteractions(form);
    }
}
