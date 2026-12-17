package com.yourapp.rentbot.bot;

import com.yourapp.rentbot.domain.UserFilter;
import com.yourapp.rentbot.flow.FlowService;
import com.yourapp.rentbot.flow.FlowStep;
import com.yourapp.rentbot.i18n.Language;
import com.yourapp.rentbot.i18n.MessageService;
import com.yourapp.rentbot.repo.UserFilterRepo;
import com.yourapp.rentbot.service.ParserService;
import com.yourapp.rentbot.ui.Keyboards;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.send.SendPhoto;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;
import org.telegram.telegrambots.meta.api.objects.message.Message;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.meta.generics.TelegramClient;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class WelcomeNavigationTest {
    private static final long USER_ID = 42L;
    private final RentBot bot = mock(RentBot.class, CALLS_REAL_METHODS);
    private final TelegramClient client = mock(TelegramClient.class);
    private final FlowService flow = mock(FlowService.class);
    private final UserFilter filter = new UserFilter();
    private final MessageService messages = new MessageService();

    @BeforeEach
    void setUp() {
        var repo = mock(UserFilterRepo.class);
        when(repo.findById(USER_ID)).thenReturn(Optional.of(filter));
        when(repo.findFullById(USER_ID)).thenReturn(Optional.of(filter));
        when(flow.getOrCreate(USER_ID)).thenReturn(filter);
        ReflectionTestUtils.setField(bot, "userFilterRepo", repo);
        ReflectionTestUtils.setField(bot, "flowService", flow);
        ReflectionTestUtils.setField(bot, "messageService", messages);
        ReflectionTestUtils.setField(bot, "telegramClient", client);
        ReflectionTestUtils.setField(bot, "ownerListingFormHandler", mock(OwnerListingFormHandler.class));
    }

    @Test
    void firstStartAttachesLanguageChoiceToPhotoWithoutSendingAMenu() throws Exception {
        start();

        var photo = ArgumentCaptor.forClass(SendPhoto.class);
        verify(client).execute(photo.capture());
        assertThat(photo.getValue().getCaption()).isEqualTo(messages.get(Language.UA, "language.choose"));
        assertThat(photo.getValue().getReplyMarkup()).isEqualTo(Keyboards.languageKeyboard());
        verifyNoMoreInteractions(client);
    }

    @Test
    void firstStartFallsBackToTextWithTheSameLanguageChoices() throws Exception {
        when(client.execute(any(SendPhoto.class))).thenThrow(new TelegramApiException("Photo unavailable"));

        start();

        var text = ArgumentCaptor.forClass(SendMessage.class);
        verify(client).execute(text.capture());
        assertThat(text.getValue().getText()).isEqualTo(messages.get(Language.UA, "language.choose"));
        assertThat(text.getValue().getReplyMarkup()).isEqualTo(Keyboards.languageKeyboard());
    }

    @Test
    void returningStartOpensTheMenuWithoutResettingTheSavedSearch() throws Exception {
        filter.setOnboarded(true);
        filter.setStep(FlowStep.CONFIRM);

        start();

        var text = ArgumentCaptor.forClass(SendMessage.class);
        verify(client).execute(text.capture());
        assertThat(text.getValue().getReplyMarkup()).isEqualTo(Keyboards.persistentNavKeyboard(Language.UA));
        verify(flow, never()).reset(USER_ID);
        verifyNoMoreInteractions(client);
    }

    @Test
    void firstSearchConfirmationInstallsTheMenuEvenWhenThereAreNoListings() throws Exception {
        var parser = mock(ParserService.class);
        when(parser.findNewListings(USER_ID)).thenReturn(List.of());
        when(flow.pretty(filter, Language.UA)).thenReturn("Saved search");
        ReflectionTestUtils.setField(bot, "parserService", parser);

        ReflectionTestUtils.invokeMethod(bot, "enableSubscriptionAndSendListings", USER_ID, USER_ID,
                filter, Language.UA);

        var text = ArgumentCaptor.forClass(SendMessage.class);
        verify(client, times(2)).execute(text.capture());
        assertThat(text.getAllValues().getFirst().getReplyMarkup())
                .isEqualTo(Keyboards.persistentNavKeyboard(Language.UA));
        assertThat(filter.isActive()).isTrue();
    }

    private void start() {
        var message = mock(Message.class);
        when(message.getFrom()).thenReturn(new User(USER_ID, "Test", false));
        when(message.getChatId()).thenReturn(USER_ID);
        when(message.getText()).thenReturn("/start");
        var update = new Update();
        update.setMessage(message);
        ReflectionTestUtils.invokeMethod(bot, "onText", update);
    }
}
