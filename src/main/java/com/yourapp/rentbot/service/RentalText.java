package com.yourapp.rentbot.service;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Czech rental card fields. Prefer a specific headline over incidental description text. */
final class RentalText {
    private RentalText() {}

    private static final String AMOUNT = "(?:\\d{1,3}(?:[\\s\\p{Z}.]\\d{3})+|\\d{3,9})";
    private static final String CURRENCY = "(?:Kč|Kc|CZK)(?!\\p{L})";
    static final Pattern PRICE = Pattern.compile(
            "(?<![\\d.])(" + AMOUNT + ")[\\s\\p{Z}]*(?:,-\\s*)?(?:" + CURRENCY
                    + "|\\+\\s*(?:(?:poplatky|služby|sluzby|energie)\\s*:?\\s*)?" + AMOUNT + "\\s*" + CURRENCY + ")",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern EXTRA_COST = Pattern.compile(
            "(?:\\b(?:kauce|kauci|jistota|jistotu|provize|provizi|poplatky|sluzby|energie|zalohy|zaloha|depozit)"
                    + "(?: (?:rk|realitni kancelari|(?:na|za) (?:energie|sluzby|vodu|elektrinu|plyn)))?"
                    + "(?: (?:ve vysi|cini|mesicne))?\\s*[:=-]?|\\+)\\s*$");
    private static final Pattern NO_FEE = Pattern.compile("\\bbez (?:provize(?: rk)?|kauce)\\s*[:,-]?\\s*$");
    private static final String OTHER_UNIT = "(?:noc|den|tyden|rok|hodinu|denne|tydne|rocne|m2|m²)(?![\\p{L}\\p{N}])";
    private static final Pattern RATE_BEFORE = Pattern.compile(
            "\\b(?:(?:za|na) (?:1 )?" + OTHER_UNIT + "|denni cena|tydenni cena|cena (?:denne|tydne|rocne))\\s*[:=-]?\\s*$");
    private static final Pattern RATE_AFTER = Pattern.compile(
            "^\\s*(?:/\\s*|za\\s+|na\\s+)?(?:1 )?" + OTHER_UNIT);
    private static final String ROOM_NAME = "(?:(?:samostatny|nepruchozi|zarizeny|volny|jednoluzkovy|jeden) ){0,3}pokoj";
    // Only an explicit offer can override a specific apartment layout in the headline.
    private static final Pattern ROOM_OFFER = Pattern.compile(
            "(?<!nejde o )(?<!nejedna se o )(?<!neni to )(?<!nikoli )(?<!ne )"
                    + "\\b(?:(?:pronajem|podnajem) (?:(?:samostatneho|nepruchoziho|zarizeneho|volneho|jednoho) ){0,3}pokoje"
                    + "|(?:pronajmu|pronajimam|nabizim|nabizime) (?:k pronajmu )?" + ROOM_NAME
                    + "|(?:hledam|hledame|shanim|shanime) spolubydlici(?:ho)?"
                    + "|(?:nabizim|nabizime) spolubydleni)\\b");
    private static final Pattern ROOM = Pattern.compile(
            "(?:^[^a-z0-9]*|[-–—,:|] *)" + ROOM_NAME + "\\b|\\bpokoj k pronajmu\\b");
    private static final Pattern SHARED = Pattern.compile("\\bspolubydleni\\b");
    private static final Pattern SHARING_CONTEXT = Pattern.compile(
            "\\b(?:ne|nikoli|bez|nejde o|nejedna se o|neni to|neni|nevhodn[ey] pro|vhodn[ey] (?:i )?pro) spolubydleni\\b"
                    + "|\\bspolubydleni (?:ne|neni mozne|vylouceno)\\b");
    private static final Pattern UNRELATED = Pattern.compile(
            "^(?:poptavka\\b|(?:hledam|hledame|shanim|shanime|poptavam|poptavame) (?:si )?(?:byt\\b|pokoj\\b|pronajem\\b|podnajem\\b|bydleni\\b|[1-9]\\s*\\+)"
                    + "|(?:prodej|prodam|koupim|vymenim)\\b"
                    + "|(?:(?:pronajem|pronajmu|nabizim k pronajmu) )?(?:garaz(?:e|i|ove stani)?|parkovaci(?:ho)? stani"
                    + "|kancelar(?:e|skych prostor)?|sklad(?:u)?|(?:nebytovych|komercnich|obchodnich) prostor)\\b)");
    static final Pattern LAYOUT = Pattern.compile(
            "\\b([1-9])\\s*(?:\\+\\s*(kk|[1-9])|kk)\\b", Pattern.CASE_INSENSITIVE);

    static int price(String text) {
        return Math.max(0, monthlyPrice(text));
    }

    // Unknown prices can be shown with an unlimited budget. Explicit non-monthly rates cannot.
    static int monthlyPrice(String text) {
        if (text == null) return 0;
        String label = normalize(text);
        var match = PRICE.matcher(label);
        while (match.find()) {
            String prefix = label.substring(Math.max(0, match.start() - 64), match.start());
            if (EXTRA_COST.matcher(prefix).find() && !NO_FEE.matcher(prefix).find()) continue;
            if (RATE_BEFORE.matcher(prefix).find()
                    || RATE_AFTER.matcher(label).region(match.end(), label.length()).find()) return -1;
            String digits = match.group(1).replaceAll("\\D", "");
            // Short amounts can be nightly rates or incidental fees before the actual rent.
            if (digits.length() < 4) continue;
            return digits.length() > 9 ? 0 : Integer.parseInt(digits);
        }
        return 0;
    }

    private static String normalize(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("[\\p{M}\\p{Cf}]+", "")
                .toLowerCase(Locale.ROOT).replaceAll("[\\p{Z}\\s]+", " ").trim();
    }

    // Match explicit Czech listing statuses, not incidental words like "rezervace" in descriptions.
    private static final Pattern CLOSED = Pattern.compile(
            "\\b(?:inzerat|nabidka) (?:jiz |uz )?(?:neni (?:aktualni|aktivni|dostupn[ay])|"
                    + "(?:byl[a]? |je )?(?:odstranen[ay]|smazan[ay]|neaktivni|ukoncen[ay]))\\b"
                    + "|\\bbyt (?:je |byl )?(?:jiz |uz )?(?:pronajat|pronajaty|rezervovan|rezervovany)\\b"
                    + "|^[^a-z0-9]*(?:(?:jiz|uz) )?(?:pronajato|rezervovano|prodano)\\b"
                    + "|(?:[-–—|:]|\\()\\s*(?:pronajato|rezervovano|prodano)[!.) ]*$");

    static boolean closedListing(String text) {
        return text != null && CLOSED.matcher(normalize(text)).find();
    }

    static boolean unrelatedTitle(String title) {
        return title != null && UNRELATED.matcher(normalize(title).replaceFirst("^[^a-z0-9]+", "")).find();
    }

    static String layout(String title, String body) {
        String result = layout(title);
        if (result == null) return layout(body);
        if (!"ROOM".equals(result) && body != null && ROOM_OFFER.matcher(normalize(body)).find()) return "ROOM";
        return result;
    }

    static String layout(String text) {
        if (text == null || text.isBlank()) return null;
        String label = normalize(text);
        if (ROOM_OFFER.matcher(label).find() || ROOM.matcher(label).find()) return "ROOM";
        if (label.contains("spolubydleni") && SHARED.matcher(SHARING_CONTEXT.matcher(label).replaceAll(" ")).find()) {
            return "ROOM";
        }
        var match = LAYOUT.matcher(label);
        if (match.find()) return match.group(1) + "+" + (match.group(2) == null ? "kk" : match.group(2));
        if (label.contains("garson")) return "1+kk";
        return null;
    }
}
