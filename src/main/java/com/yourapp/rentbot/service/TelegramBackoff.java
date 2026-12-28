package com.yourapp.rentbot.service;

import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.meta.exceptions.TelegramApiRequestException;

import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

/** Shared pause for scheduled listing deliveries and contextual offers. */
final class TelegramBackoff {
    private static final Pattern LIMITED = Pattern.compile("(?i)\\[429]|too many requests|\\bHTTP 429\\b");
    private static final Pattern RETRY = Pattern.compile("(?i)retry[ _-]+after\\D{0,8}(\\d{1,9})\\b");
    private final AtomicLong until = new AtomicLong();
    private final LongSupplier clock;

    TelegramBackoff(LongSupplier clock) { this.clock = clock; }

    boolean paused() { return clock.getAsLong() < until.get(); }

    static boolean isLimited(TelegramApiException error) {
        return (error instanceof TelegramApiRequestException api && Integer.valueOf(429).equals(api.getErrorCode()))
                || LIMITED.matcher(String.valueOf(error.getMessage())).find();
    }

    boolean observe(TelegramApiException error) {
        if (!isLimited(error)) return false;
        String message = String.valueOf(error.getMessage());
        var request = error instanceof TelegramApiRequestException api ? api : null;
        Integer seconds = request != null && request.getParameters() != null
                ? request.getParameters().getRetryAfter() : null;
        if (seconds == null || seconds <= 0) {
            var match = RETRY.matcher(message);
            seconds = match.find() ? Math.max(1, Integer.parseInt(match.group(1))) : 60;
        }
        until.accumulateAndGet(clock.getAsLong() + seconds * 1000L, Math::max);
        org.slf4j.LoggerFactory.getLogger(TelegramBackoff.class)
                .warn("Telegram notification cooldown retryAfterSeconds={}", seconds);
        return true;
    }
}
