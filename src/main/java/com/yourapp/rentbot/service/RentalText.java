package com.yourapp.rentbot.service;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Czech rental card fields. Prefer a specific headline over incidental description text. */
final class RentalText {
    private RentalText() {}

    static final Pattern PRICE = Pattern.compile(
            "(?<![\\d.])(\\d{1,3}(?:[\\s\\p{Z}.]\\d{3})+|\\d{4,9})[\\s\\p{Z}]*(?:Kč|Kc|CZK)(?!\\p{L})",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern ROOM = Pattern.compile(
            "\\b(spolubydleni|pronajem (?:samostatneho |nepruchoziho )?pokoje|pokoj (?:k pronajmu|v byte)|pronajmu (?:samostatny )?pokoj)\\b|^(?:samostatny |nepruchozi )?pokoj\\b");
    static final Pattern LAYOUT = Pattern.compile(
            "\\b([1-9])\\s*(?:\\+\\s*(kk|[1-9])|kk)\\b", Pattern.CASE_INSENSITIVE);

    static int price(String text) {
        if (text == null) return 0;
        var match = PRICE.matcher(text);
        if (!match.find()) return 0;
        String digits = match.group(1).replaceAll("\\D", "");
        return digits.length() > 9 ? 0 : Integer.parseInt(digits);
    }

    static String layout(String title, String body) {
        String result = layout(title);
        return result != null ? result : layout(body);
    }

    static String layout(String text) {
        if (text == null || text.isBlank()) return null;
        String label = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT).replaceAll("[\\p{Z}\\s]+", " ").trim();
        if (ROOM.matcher(label).find()) return "ROOM";
        var match = LAYOUT.matcher(label);
        if (match.find()) return match.group(1) + "+" + (match.group(2) == null ? "kk" : match.group(2));
        if (label.contains("garson")) return "1+kk";
        return null;
    }
}
