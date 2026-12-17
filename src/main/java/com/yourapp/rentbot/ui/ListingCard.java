package com.yourapp.rentbot.ui;

import com.yourapp.rentbot.i18n.Language;
import org.telegram.telegrambots.meta.api.objects.MessageEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public record ListingCard(String text, List<MessageEntity> entities) {

    public static ListingCard format(String title, Integer priceCzk, String locality, String source,
                                     String freshness, String ownerBadge, String position, Language lang) {
        // Keep the full set of fields within Telegram's 1024-character photo caption limit.
        String heading = field(title, 300);
        String price = priceText(priceCzk, lang);
        String details = field(source, 160);
        if (!freshness.isBlank()) {
            details = freshness + " · " + details;
        }

        StringBuilder text = new StringBuilder(heading)
                .append('\n').append(price)
                .append('\n').append(field(locality, 300))
                .append("\n\n").append(details);
        if (!ownerBadge.isBlank()) {
            text.append('\n').append(ownerBadge.strip());
        }
        if (!position.isBlank()) {
            text.append('\n').append(position);
        }

        List<MessageEntity> entities = new ArrayList<>();
        entities.add(bold(0, heading.length()));
        if (priceCzk != null && priceCzk > 0) {
            entities.add(bold(heading.length() + 1, price.length()));
        }
        return new ListingCard(text.toString(), List.copyOf(entities));
    }

    private static String priceText(Integer priceCzk, Language lang) {
        if (priceCzk == null || priceCzk <= 0) {
            return "—";
        }
        String period = switch (lang) {
            case RU -> "мес.";
            case CZ -> "měs.";
            case EN -> "month";
            default -> "міс.";
        };
        return String.format(Locale.ROOT, "%,d", priceCzk).replace(',', ' ') + " Kč / " + period;
    }

    private static String field(String value, int limit) {
        if (value == null || value.isBlank()) {
            return "—";
        }
        String text = value.strip();
        if (text.length() <= limit) {
            return text;
        }
        int end = limit - 1;
        if (Character.isHighSurrogate(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(0, end) + "…";
    }

    private static MessageEntity bold(int offset, int length) {
        return MessageEntity.builder().type("bold").offset(offset).length(length).build();
    }
}
