package com.yourapp.rentbot.service.dto;

import java.time.LocalDateTime;

public record ListingDto(
        String title,
        int priceCzk,
        String link,
        String layout,
        String locality,
        String photoUrl,
        String source,
        LocalDateTime foundAt,
        String ownerContact
) {
    public ListingDto(String title, int priceCzk, String link, String layout, String locality,
                      String photoUrl, String source, LocalDateTime foundAt) {
        this(title, priceCzk, link, layout, locality, photoUrl, source, foundAt, null);
    }
}