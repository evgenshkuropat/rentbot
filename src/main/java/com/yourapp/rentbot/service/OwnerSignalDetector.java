package com.yourapp.rentbot.service;

import com.yourapp.rentbot.service.dto.ListingDto;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Detects cautious, text-based signs that a listing may be offered directly by an owner.
 * This is deliberately not a verification: only listings added and approved in the bot are verified.
 */
public final class OwnerSignalDetector {

    public static final String POSSIBLE_OWNER_MARKER = "|possible-owner";

    enum Signal { POSSIBLE_OWNER, AGENCY, UNKNOWN }

    private static final Pattern DIRECT = Pattern.compile(
            "\\b(?:(?:primy|soukromy|jsem|primo jako) (?:majitel|vlastnik)|(?:prima|soukroma|jsem|primo jako) (?:majitelka|vlastnice)"
                    + "|(?:primo|primym) (?:majitel|majitelem|vlastnik|vlastnikem)"
                    + "|(?:primo od|od primeho|pronajem od|byt od|^od) (?:majitele|vlastnika|majitelky|vlastnice)"
                    + "|(?:majitel|majitelka|vlastnik) (?:pronajme|pronajima)"
                    + "|pronajima (?:majitel|majitelka|vlastnik)"
                    + "|(?:pronajimam|pronajmu) (?:svuj|vlastni) (?:byt|pokoj|dum)"
                    + "|soukromy pronajem|bez (?:realitni kancelare|realitky|rk))\\b");
    // A reference to a waived fee is neither evidence of an agent nor proof of ownership.
    private static final Pattern AGENCY_EXCLUSION = Pattern.compile(
            "\\bbez (?:provize (?:rk|realitni kancelari|realitni kancelare|zprostredkovatele)"
                    + "|realitni kancelare|realitky|rk)\\b");
    private static final Pattern AGENCY = Pattern.compile(
            "\\b(?:realitni (?:kancelar[eiy]?|makler(?:ka|e|i)?)|rk (?:nabizi|zprostredkuje)"
                    + "|(?:kontaktujte|volejte) maklere|makler(?:ka)? (?:nabizi|zprostredkuje)"
                    + "|zprostredkuje(?:me)?|zprostredkuji|nase spolecnost"
                    + "|provize (?:rk|realitni|zprostredkovatele)|(?:ve? )?vyhradnim zastoupeni"
                    + "|v zastoupeni (?:majitele|majitelky|vlastnika)|zastupujeme majitele)\\b");
    private static final Pattern DENIAL = Pattern.compile(
            "\\b(?:nejsem (?:(?:primy|prima) )?(?:majitel|majitelka|vlastnik|vlastnice)|(?:neni|nejde o|ne) (?:primo )?od majitele"
                    + "|nejde o (?:soukromy pronajem|pronajem bez rk|pronajem od majitele))\\b");

    private OwnerSignalDetector() {
    }

    static Signal classify(String text) {
        String normalized = normalize(text);
        if (AGENCY.matcher(AGENCY_EXCLUSION.matcher(normalized).replaceAll(" ")).find()) return Signal.AGENCY;
        if (DENIAL.matcher(normalized).find()) return Signal.UNKNOWN;
        return DIRECT.matcher(normalized).find() ? Signal.POSSIBLE_OWNER : Signal.UNKNOWN;
    }

    public static boolean hasPossibleOwnerSignal(String text) {
        return classify(text) == Signal.POSSIBLE_OWNER;
    }

    public static String sourceWithPossibleOwnerSignal(String source, String text) {
        String safeSource = source == null ? "" : source;
        if (isVerifiedOwnerSource(safeSource) || safeSource.endsWith(POSSIBLE_OWNER_MARKER)
                || !hasPossibleOwnerSignal(text)) {
            return safeSource;
        }
        return safeSource + POSSIBLE_OWNER_MARKER;
    }

    public static boolean isPossibleOwnerListing(ListingDto listing) {
        return listing != null && listing.source() != null
                && listing.source().toLowerCase(Locale.ROOT).contains(POSSIBLE_OWNER_MARKER);
    }

    public static boolean isVerifiedOwnerListing(ListingDto listing) {
        return listing != null && isVerifiedOwnerSource(listing.source());
    }

    public static String visibleSource(String source) {
        if (source == null) {
            return "";
        }
        int markerIndex = source.toLowerCase(Locale.ROOT).indexOf(POSSIBLE_OWNER_MARKER);
        return markerIndex >= 0 ? source.substring(0, markerIndex).trim() : source;
    }

    public static boolean isVerifiedOwnerSource(String source) {
        if (source == null) {
            return false;
        }
        String normalized = source.trim().toLowerCase(Locale.ROOT);
        return normalized.equals("owner") || normalized.startsWith("owner:") || normalized.equals("власник");
    }

    private static String normalize(String text) {
        if (text == null) {
            return "";
        }
        String withoutAccents = Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("[\\p{M}\\p{Cf}]+", "");
        return withoutAccents.toLowerCase(Locale.ROOT).replaceAll("[\\p{Z}\\s]+", " ").trim();
    }
}
