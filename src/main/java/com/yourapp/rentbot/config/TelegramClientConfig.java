package com.yourapp.rentbot.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.telegram.telegrambots.client.okhttp.OkHttpTelegramClient;
import org.telegram.telegrambots.meta.generics.TelegramClient;

@Configuration
public class TelegramClientConfig {

    @Bean
    public TelegramClient telegramClient(@Value("${telegram.bot.token}") String token) {
        // A lost response does not imply a failed send. Do not replay a POST automatically.
        var http = new okhttp3.OkHttpClient.Builder()
                .retryOnConnectionFailure(false)
                .callTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
                .build();
        return new OkHttpTelegramClient(http, token);
    }
}