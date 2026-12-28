package com.yourapp.rentbot.ui;

import com.yourapp.rentbot.i18n.Language;
import org.telegram.telegrambots.meta.api.objects.MessageEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public record ListingCard(String text, List<MessageEntity> entities) {

    public static ListingCard format(String title, Integer priceCzk, String locality, String source,
                                     String freshness, String ownerBadge, String position, Language lang, String contact) {
        // Keep the full set of fields within Telegram's 1024-character photo caption limit.
        String contactLine = contactLine(contact, lang);
        String price = priceText(priceCzk, lang);
        String details = field(source, 160);
        if (!freshness.isBlank()) {
            details = freshness + " · " + details;
        }

        // Reserve the contact and footer before shortening the two variable-length fields.
        int reserved = contactLine.length() + price.length() + details.length()
                + ownerBadge.length() + position.length() + 6;
        int limit = Math.max(2, Math.min(300, (1024 - reserved) / 2));
        String heading = field(title, limit);
        StringBuilder text = new StringBuilder(heading)
                .append('\n').append(price)
                .append('\n').append(field(locality, limit))
                .append(contactLine)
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

    public static String contactLine(String contact, Language lang) {
        if (contact == null || contact.isBlank()) return "";
        String label = switch (lang) {
            case RU -> "Контакт владельца";
            case UA -> "Контакт власника";
            case CZ -> "Kontakt na majitele";
            case EN -> "Owner contact";
        };
        return "\n📞 " + label + " · " + contact.strip();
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
