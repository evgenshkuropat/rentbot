package com.yourapp.rentbot.bot;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourapp.rentbot.domain.Region;
import com.yourapp.rentbot.domain.UserFilter;
import com.yourapp.rentbot.i18n.Language;
import com.yourapp.rentbot.i18n.MessageService;
import com.yourapp.rentbot.repo.UserFilterRepo;
import com.yourapp.rentbot.ui.WidgetMenu;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;
import org.telegram.telegrambots.meta.api.objects.chat.Chat;
import org.telegram.telegrambots.meta.api.objects.message.Message;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.meta.generics.TelegramClient;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.zip.Deflater;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class WidgetMenuTest {
    @Test void failureIncludesApiReasonButRedactsTokensUrlsAndLineBreaks() {
        var error = mock(org.telegram.telegrambots.meta.exceptions.TelegramApiRequestException.class);
        when(error.getErrorCode()).thenReturn(400);
        when(error.getApiResponse()).thenReturn("Bad Request: widget not allowed\nhttps://api.telegram.org/bot123456:secret/sendWidget 123456:secret");
        assertThat(WidgetMenu.failure(error, "123456:secret"))
                .contains("code=400", "widget not allowed")
                .doesNotContain("123456", "secret", "https://", "\n");
        assertThat(WidgetMenu.failure(new IllegalArgumentException("secret"), "secret"))
                .isEqualTo("errorType=IllegalArgumentException");
    }

    @Test void pilotAcceptsOnlyPrivateAdminAndKnownActions() {
        assertThat(WidgetMenu.action("/widget", 42, 42, 42)).isEqualTo("open");
        assertThat(WidgetMenu.action("/start widget_search", 42, 42, 42)).isEqualTo("search");
        assertThat(WidgetMenu.action("/widget", 43, 43, 42)).isNull();
        assertThat(WidgetMenu.action("/widget", -1, 42, 42)).isNull();
        assertThat(WidgetMenu.action("/start widget_delete", 42, 42, 42)).isNull();
    }

    @Test void htmlEscapesFilterDataAndFitsTelegramLimitsInAllLanguages() {
        var user = user();
        var region = new Region(); region.setTitle("<script>alert('x')</script>"); user.setRegion(region);
        for (Language lang : Language.values()) {
            String html = WidgetMenu.render(user, lang, "@zhytloCZ_bot");
            assertThat(html).doesNotContain("<script>").contains("&lt;script&gt;", "?start=widget_search", "?start=widget_legacy");
            byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
            assertThat(bytes.length).isLessThanOrEqualTo(32768);
            Deflater zip = new Deflater(9);
            try {
                zip.setInput(bytes); zip.finish();
                assertThat(zip.deflate(new byte[32768])).isLessThanOrEqualTo(4096);
                assertThat(zip.finished()).isTrue();
            } finally { zip.end(); }
        }
        assertThatThrownBy(() -> WidgetMenu.render(user, Language.RU, "bad/name")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void adapterUsesBotApiFieldNamesAndReadsWidgetResponseWithOldMessageModel() throws Exception {
        var request = new SendMenuWidget(42, "<b>Menu</b>", "Use /menu", null);
        var json = new ObjectMapper().readTree(new ObjectMapper().writeValueAsString(request));
        assertThat(json.get("chat_id").asLong()).isEqualTo(42);
        assertThat(json.get("allow_queries").asBoolean()).isFalse();
        assertThat(json.has("method")).isFalse();
        assertThat(request.deserializeResponse("{\"ok\":true,\"result\":{\"message_id\":1,\"date\":1,\"chat\":{\"id\":42,\"type\":\"private\"},\"widget\":{\"html\":\"test\"}}}").getMessageId()).isEqualTo(1);
    }

    @Test void adminCommandSendsWidgetAndApiFailureFallsBackToClassicKeyboard() throws Exception {
        var client = mock(TelegramClient.class);
        var bot = bot(client);
        bot.consume(update(42, 42, "/widget"));
        verify(client).execute(any(SendMenuWidget.class));
        when(client.execute(any(SendMenuWidget.class))).thenThrow(new TelegramApiException("Unavailable"));
        bot.consume(update(42, 42, "/widget"));
        verify(client).execute(argThat((org.telegram.telegrambots.meta.api.methods.botapimethods.BotApiMethodMessage request) -> request instanceof SendMessage message && message.getReplyMarkup() != null && message.getText().contains("Обычное меню")));
    }

    @Test void unauthorizedCommandNeverSendsWidget() throws Exception {
        var client = mock(TelegramClient.class);
        var bot = bot(client);
        bot.consume(update(43, 43, "/widget"));
        bot.consume(update(-100, 42, "/start widget_search"));
        verify(client, never()).execute(any(SendMenuWidget.class));
    }

    private static RentBot bot(TelegramClient client) {
        var bot = mock(RentBot.class, CALLS_REAL_METHODS);
        var repo = mock(UserFilterRepo.class);
        when(repo.findById(anyLong())).thenReturn(Optional.of(user()));
        when(repo.findFullById(anyLong())).thenReturn(Optional.of(user()));
        var messages = mock(MessageService.class);
        when(messages.get(any(), anyString())).thenReturn("Access denied");
        ReflectionTestUtils.setField(bot, "telegramClient", client);
        ReflectionTestUtils.setField(bot, "userFilterRepo", repo);
        ReflectionTestUtils.setField(bot, "messageService", messages);
        ReflectionTestUtils.setField(bot, "adminId", 42L);
        ReflectionTestUtils.setField(bot, "widgetBotUsername", "zhytloCZ_bot");
        return bot;
    }
    private static UserFilter user() {
        var user = new UserFilter(); user.setLanguage(Language.RU); user.setLayout("2+kk"); user.setMaxPrice(20000); return user;
    }
    private static Update update(long chatId, long userId, String text) {
        var chat = Chat.builder().id(chatId).type(chatId > 0 ? "private" : "group").build();
        var user = new User(userId, "Test", false);
        var message = new Message(); message.setChat(chat); message.setFrom(user); message.setText(text);
        var update = new Update(); update.setMessage(message); return update;
    }
}
