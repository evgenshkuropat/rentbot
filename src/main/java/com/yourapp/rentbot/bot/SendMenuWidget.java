package com.yourapp.rentbot.bot;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.telegram.telegrambots.meta.api.methods.botapimethods.BotApiMethodMessage;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.ReplyKeyboard;

/** sendWidget adapter for telegrambots 9.3; no changes to polling or its Update model. */
public final class SendMenuWidget extends BotApiMethodMessage {
    private final long chatId;
    private final String html;
    private final String caption;
    private final ReplyKeyboard keyboard;

    public SendMenuWidget(long chatId, String html, String caption, ReplyKeyboard keyboard) {
        this.chatId = chatId;
        this.html = html;
        this.caption = caption;
        this.keyboard = keyboard;
    }
    @Override @JsonIgnore public String getMethod() { return "sendWidget"; }
    @JsonProperty("chat_id") public long getChatId() { return chatId; }
    @JsonProperty("html") public String getHtml() { return html; }
    @JsonProperty("caption") public String getCaption() { return caption; }
    @JsonProperty("allow_queries") public boolean getAllowQueries() { return false; }
    @JsonProperty("reply_markup") public ReplyKeyboard getReplyMarkup() { return keyboard; }
    @Override public void validate() {
        if (chatId <= 0 || html == null || html.isBlank()) throw new IllegalArgumentException("Invalid private widget message");
    }
}
