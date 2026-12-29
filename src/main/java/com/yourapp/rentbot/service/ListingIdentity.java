package com.yourapp.rentbot.service;

import com.yourapp.rentbot.service.dto.ListingDto;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Conservative matching across sources and delivery history. Missing evidence leaves the link independent. */
final class ListingIdentity {
    private ListingIdentity() {}

    private static final Pattern HOUSE = Pattern.compile(
            "^([a-z .'-]+?) (\\d+[a-z]?(?:/\\d+[a-z]?)?)$");
    private static final Pattern AREA = Pattern.compile(
            "(?<![\\d.,+])(\\d+(?:[.,]\\d+)?) *m[2²](?![\\p{L}\\p{N}])");
    private static final Pattern EXACT_LAYOUT = Pattern.compile("[1-9]\\d?\\+(?:kk|1)");
    private static final Pattern LAYOUT = Pattern.compile("\\b[1-9]\\d? *(?:\\+ *(?:kk|[1-9])|kk)\\b");
    private static final Pattern PRAHA_NUMBER = Pattern.compile(
            "^praha *-? *([1-9]|1\\d|2[0-2])\\b");
    private static final Pattern UNCERTAIN_AREA = Pattern.compile(
            "(?:(?<![+\\d])\\d{1,4} *(?:-|az)|\\b(?:cca\\.?|asi|priblizne|do|od|az|"
            + "balkon(?:u|em)?|teras(?:a|y|ou)|sklep(?:a|em)?|zahrad(?:a|y|ou)|lodzie|lodzii) *:?) *$");
    private static final Pattern ACCESSORY_AFTER = Pattern.compile(
            "^ *(?:balkonu|terasy|sklepa|zahrady|lodzie)\\b");
    private static final Pattern UNIT = Pattern.compile(
            "\\b(?:byt(?:u)?|jednotka|jednotky) *(?:c\\.|cislo\\b|#|c\\b|c(?=\\d)) *:? *"
            + "|\\b(?:c\\.?|cislo) (?:bytu|jednotky) *:? *");
    private static final Pattern UNIT_CODE = Pattern.compile(
            "[a-z0-9]+(?:(?:[.-]| */ *)[a-z0-9]+)*(?: [a-z]\\b)?");
    private static final Pattern FLOOR = Pattern.compile(
            "\\b(patro|podlazi) *:? *(\\d+)\\b"
            + "|\\b(\\d+)\\.? *(patr[oea]|podlazi|[np]\\.? *p)\\b|\\bprizemi\\b");

    static String fingerprint(ListingDto row) {
        String signature = signature(row);
        if (signature == null) return null;
        try {
            var digest = java.security.MessageDigest.getInstance("SHA-256");
            return java.util.HexFormat.of().formatHex(digest.digest(
                    ("v1|" + signature).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static String signature(ListingDto row) {
        if (row.priceCzk() <= 0 || row.layout() == null || row.title() == null || row.locality() == null
                || OwnerSignalDetector.isVerifiedOwnerListing(row)) return null;
        String layout = canonicalLayout(fold(row.layout()));
        if (!EXACT_LAYOUT.matcher(layout).matches()) return null;
        String address = addressKey(row.locality());
        if (address == null) return null;

        String title = fold(row.title());
        String headlineLayout = RentalText.layout(title);
        if (headlineLayout != null && !layout.equals(headlineLayout)) return null;
        var stated = LAYOUT.matcher(title);
        while (stated.find()) {
            if (!layout.equals(canonicalLayout(stated.group()))) return null;
        }
        var area = AREA.matcher(title);
        if (!area.find() || UNCERTAIN_AREA.matcher(title.substring(0, area.start())).find()) return null;
        if (ACCESSORY_AFTER.matcher(title.substring(area.end())).find()) return null;
        BigDecimal size = new BigDecimal(area.group(1).replace(',', '.')).stripTrailingZeros();
        if (size.signum() <= 0 || area.find()) return null;
        // Keep explicit unit/floor information, including when only one advert provides it.
        List<String> details = new ArrayList<>();
        var unit = UNIT.matcher(title);
        while (unit.find()) {
            var code = UNIT_CODE.matcher(title).region(unit.end(), title.length());
            if (!code.lookingAt() || code.group().chars().noneMatch(Character::isDigit)) return null;
            details.add("byt c. " + code.group().replaceAll(" */ *", "/"));
        }
        var floor = FLOOR.matcher(title);
        while (floor.find()) {
            if (floor.group(1) != null) {
                details.add(floor.group(2) + ". " + floor.group(1));
            } else if (floor.group(3) != null) {
                String kind = floor.group(4).replace(".", "").replace(" ", "");
                // Czech patro and NP are different numbering systems.
                details.add(floor.group(3) + ". " + (kind.startsWith("patr") ? "patro" : kind));
            } else {
                details.add("prizemi");
            }
        }
        return address + "|" + layout + "|" + size.toPlainString() + "|" + row.priceCzk() + "|" + details;
    }

    private static String canonicalLayout(String value) {
        String compact = value.replace(" ", "");
        if (compact.endsWith("kk") && !compact.contains("+")) {
            return compact.substring(0, compact.length() - 2) + "+kk";
        }
        return compact;
    }

    private static String addressKey(String locality) {
        String address = fold(locality).replaceAll(" */ *", "/");
        if (!address.contains(",")) return null;
        String street = null;
        List<String> places = new ArrayList<>();
        boolean hasCity = false;
        for (String part : address.split(" *, *", -1)) {
            if (part.isBlank()) return null;
            // Keep the postal code, city part and both house numbers when supplied.
            part = part.replaceFirst("^(\\d{3}) (\\d{2}) ", "$1$2 ");
            String place = part.replaceFirst("^\\d{5} ", "");
            String normalized = PRAHA_NUMBER.matcher(place).replaceFirst("praha $1");
            part = part.substring(0, part.length() - place.length()) + normalized;
            String city = normalized.replaceFirst(" +\\d+\\b.*", "");
            if (knownCity(city) || knownCity(city.replaceFirst(" *-.*", ""))) {
                hasCity = true;
            } else if (HOUSE.matcher(part).matches()) {
                if (street != null) return null;
                street = part;
                continue;
            }
            places.add(part);
        }
        return hasCity && street != null ? street + "," + String.join(",", places) : null;
    }

    private static boolean knownCity(String city) {
        return SrealityParser.getDistrictId(city.toUpperCase(Locale.ROOT).replace(' ', '_').replace('-', '_')) != null;
    }

    private static String fold(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").replaceAll("\\p{Cf}", "")
                .toLowerCase(Locale.ROOT).replaceAll("[–—−]", "-").replaceAll("[\\p{Z}\\s]+", " ").trim();
    }
}
