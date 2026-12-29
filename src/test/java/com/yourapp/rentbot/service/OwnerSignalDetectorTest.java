package com.yourapp.rentbot.service;

import com.yourapp.rentbot.service.dto.ListingDto;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class OwnerSignalDetectorTest {

    @Test
    void detectsDirectOwnerPhrasesEvenWithCzechAccents() {
        assertThat(OwnerSignalDetector.hasPossibleOwnerSignal(
                "Pronájem bytu přímo od majitele, bez realitky"))
                .isTrue();
    }

    @Test
    void doesNotTreatAgencyListingAsPossibleOwner() {
        assertThat(OwnerSignalDetector.hasPossibleOwnerSignal(
                "Realitní kancelář zprostředkuje pronájem přímo od majitele"))
                .isFalse();
    }

    @Test
    void keepsVerifiedAndPossibleOwnerListingsSeparate() {
        ListingDto possible = listing("Bazoš|possible-owner");
        ListingDto verified = listing("Owner");

        assertThat(OwnerSignalDetector.isPossibleOwnerListing(possible)).isTrue();
        assertThat(OwnerSignalDetector.isVerifiedOwnerListing(possible)).isFalse();
        assertThat(OwnerSignalDetector.isVerifiedOwnerListing(verified)).isTrue();
    }

    @Test
    void distinguishesOwnersFromFeesAndIncidentalReferences() {
        for (String text : java.util.List.of("Přímá majitelka", "Pronájem od majitele", "Jsem majitelka", "Pronajímám svůj byt", "Přímo\u00a0od vlastníka",
                "Bez RK, bez provize", "Přímý majitel, bez provize RK", "Pronájem bez realitní kanceláře")) {
            assertThat(OwnerSignalDetector.hasPossibleOwnerSignal(text)).as(text).isTrue();
        }
        for (String text : java.util.List.of("Bez provize", "Bez provize RK", "Souhlas od majitele",
                "Nejsem přímý majitel", "Nejsem přímá majitelka", "Není přímo od majitele", "Nepřímý majitel", "Bez RKO")) {
            assertThat(OwnerSignalDetector.hasPossibleOwnerSignal(text)).as(text).isFalse();
        }
    }

    @Test
    void conflictingAgencySignalsSuppressOnlyTheBadge() {
        for (String text : java.util.List.of("Zprostředkujeme pronájem přímo od majitele",
                "Bez RK, kontaktujte makléře", "Ve výhradním zastoupení, přímý majitel",
                "V zastoupení vlastníka, bez realitky", "Bez provize RK, realitní kancelář nabízí byt bez RK")) {
            assertThat(OwnerSignalDetector.classify(text)).as(text).isEqualTo(OwnerSignalDetector.Signal.AGENCY);
            assertThat(OwnerSignalDetector.sourceWithPossibleOwnerSignal("Bazoš", text)).isEqualTo("Bazoš");
        }
    }

    private static ListingDto listing(String source) {
        return new ListingDto("Pronájem bytu", 20_000, "https://example.test/1", "2", "Praha", null, source, LocalDateTime.now());
    }
}
