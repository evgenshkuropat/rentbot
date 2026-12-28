package com.yourapp.rentbot.service;

import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RentalTextTest {
    @Test void parsesPriceWithoutJoiningDistrictOrArea() {
        for (String amount : List.of("15 000 Kč", "15000 Kč", "15.000 CZK", "15 000 KČ", "15 000 Kc")) {
            assertThat(RentalText.price("Praha 4 " + amount + " + 3 000 Kč")).isEqualTo(15000);
        }
        assertThat(RentalText.price("Praha 10, 52 m², 300 km")).isZero();
        assertThat(RentalText.price("120000 Kč")).isEqualTo(120000);
    }

    @Test void recognizesApartmentsAndExplicitRoomOffers() {
        assertThat(RentalText.layout("Byt 2 + KK, obývací pokoj a ložnice")).isEqualTo("2+kk");
        assertThat(RentalText.layout("Byt 3kk", "Samostatný pokoj k pronájmu")).isEqualTo("3+kk");
        assertThat(RentalText.layout("Pronájem pokoje v bytě 3+1")).isEqualTo("ROOM");
        assertThat(RentalText.layout("Pokoj v bytě 2+kk")).isEqualTo("ROOM");
        assertThat(RentalText.layout("Samostatný pokoj, Brno")).isEqualTo("ROOM");
        assertThat(RentalText.layout("Byt 4+2")).isEqualTo("4+2");
        assertThat(RentalText.layout("Garsonka v Kolíně")).isEqualTo("1+kk");
        assertThat(RentalText.layout("Nájem 15000 + 1000 Kč")).isNull();
    }

    @Test void distinguishesAgencyFromExplicitNoAgencyPhrase() {
        assertThat(OwnerSignalDetector.hasPossibleOwnerSignal("Bez realitní kanceláře")).isTrue();
        assertThat(OwnerSignalDetector.hasPossibleOwnerSignal("RK nabízí byt přímo od majitele")).isFalse();
        assertThat(OwnerSignalDetector.hasPossibleOwnerSignal("Realitní kancelář nabízí byt bez RK")).isFalse();
    }

    @Test void bezrealitkyParsesUnspacedAmountAndSpacedLayout() {
        var doc = Jsoup.parse("""
                <article><a href="/profil">Profil</a><a href="/nemovitosti-byty-domy/123"><h2>Pronájem bytu 2 + kk, Praha 4</h2></a>
                <p>Obývací pokoj a ložnice</p><span>15000 Kč</span></article>
                """);
        var row = new BezrealitkyParser().parsePage(doc, new HashSet<>()).getFirst();
        assertThat(row.priceCzk()).isEqualTo(15000);
        assertThat(row.layout()).isEqualTo("2+kk");
    }

    @Test void bazosUsesCardPriceAndNeverBorrowsNeighbourPrice() {
        var doc = Jsoup.parse("""
                <div><a href="/inzerat/1">Byt 1+1</a></div>
                <div><a href="/inzerat/2">Byt 2+kk</a><p>Kauce 30000 Kč</p>
                <p class="inzeratycena">15.000 Kč</p></div>
                """);
        var parser = new BazosParser();
        var links = doc.select("a");
        assertThat(parser.extractPrice(parser.findReasonableContainer(links.first()))).isZero();
        assertThat(parser.extractPrice(parser.findReasonableContainer(links.last()))).isEqualTo(15000);
    }

    @Test void srealityFindsPriceOutsideLongTitleButWithinCard() {
        var doc = Jsoup.parse("""
                <div><a href="/detail/pronajem/byt/2+kk/praha/1">Pronájem bytu 2+kk v centru města Praha 4</a>
                <span>15 000 Kč / měsíc Praha 4</span><img src="https://example.test/1.jpg"></div>
                <div><a href="/detail/pronajem/byt/2+kk/praha/2">Byt 2+kk</a></div>
                """);
        var rows = new SrealityParser().parseHtmlListings(doc);
        assertThat(rows).hasSize(2);
        assertThat(rows.getFirst().priceCzk()).isEqualTo(15000);
        assertThat(rows.getFirst().locality()).isEqualTo("Praha 4");
        assertThat(rows.getFirst().photoUrl()).isEqualTo("https://example.test/1.jpg");
        assertThat(rows.getLast().priceCzk()).isZero();
        assertThat(rows.getLast().photoUrl()).isNull();
    }
}
