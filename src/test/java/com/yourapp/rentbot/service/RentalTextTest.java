package com.yourapp.rentbot.service;

import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RentalTextTest {
    @Test void recognizesClosedListingsWithoutMistakingNegationsForStatuses() {
        for (String text : List.of("REZERVOVÁNO - Byt 2+1", "Byt 2+kk (pronajato)", "Nabídka byla odstraněna",
                "Inzerát už není aktivní", "Byt je již pronajatý", "Prodáno!")) {
            assertThat(RentalText.closedListing(text)).as(text).isTrue();
        }
        for (String text : List.of("Byt není rezervován", "Možnost rezervace", "Dosud nepronajato",
                "Byt je volný, parkovací místo je rezervováno", "Pronajmu byt 2+kk")) {
            assertThat(RentalText.closedListing(text)).as(text).isFalse();
        }
    }

    @Test void skipsClosedCardsWithoutAffectingNeighbours() {
        var doc = Jsoup.parse("""
                <div><a href="/detail/pronajem/byt/2+kk/praha/1">REZERVOVÁNO Byt 2+kk</a> 15000 Kč</div>
                <div><a href="/detail/pronajem/byt/2+kk/praha/2">Byt 2+kk</a> 15000 Kč</div>
                """);
        var rows = new SrealityParser().parseHtmlListings(doc);
        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst().link()).endsWith("/2");
    }

    @Test void separatesAdditionalChargesFromRent() {
        for (String fee : List.of("Provize RK", "Poplatky za služby", "Záloha na elektřinu", "Kauce ve výši")) {
            assertThat(RentalText.monthlyPrice(fee + " 4 500 Kč, nájem 15 000 Kč")).as(fee).isEqualTo(15000);
            assertThat(RentalText.monthlyPrice(fee + " 4 500 Kč")).as(fee).isZero();
        }
        assertThat(RentalText.price("Internet 500 Kč, nájem 15000 Kč")).isEqualTo(15000);
        assertThat(RentalText.price("Bez provize RK: 15000 Kč + 900 Kč")).isEqualTo(15000);
    }

    @Test void rejectsShortTermRatesOnEitherSideOfAmount() {
        for (String rate : List.of("Cena za noc: 1200 Kč", "900 Kč/den", "4500 Kč / 1 týden",
                "Za rok 180000 Kč", "Cena za m²: 350 Kč", "Denní cena 4500 Kč")) {
            assertThat(RentalText.monthlyPrice(rate)).as(rate).isNegative();
        }
        var parser = new BazosParser();
        assertThat(parser.extractPrice(Jsoup.parse("<p class=inzeratycena>4500,- Kč/týden</p>"))).isZero();
        assertThat(parser.extractPrice(Jsoup.parse("<p class=inzeratycena>15000,-</p>"))).isEqualTo(15000);
    }

    @Test void rentIsNotDepositCommissionOrUtilities() {
        for (String text : List.of("Kauce 30 000 Kč, nájem 15 000 Kč", "15 000 + 3 000 Kč",
                "Nájem 15000 + poplatky 3500 Kč", "15 000 + služby 3000 Kč",
                "Poplatky: 3 500 Kč, nájemné 15000 Kč", "Provize 12.000 Kč, nájem 15 000,- Kč",
                "Zálohy na energie 4200 Kč, cena 15 000 CZK", "Bez kauce 15 000 Kč")) {
            assertThat(RentalText.price(text)).as(text).isEqualTo(15000);
        }
        for (String text : List.of("Kauce 18000 Kč", "Nájem dohodou + 3500 Kč", "4500 Kč / týden",
                "3000 Kč za noc", "Pokoj 6000 Kč/den", "10000 Kč/m²")) {
            assertThat(RentalText.price(text)).as(text).isZero();
        }
    }

    @Test void distinguishesWantsCommercialSpaceAndRoomAdsFromFlats() {
        for (String title : List.of("Hledáme byt 2+kk", "Poptávka po pronájmu 3+1", "Sháním pronájem 1+1",
                "Pronájem kanceláře 2+kk", "Prodej 2+1", "Pronájem garáže", "Pronájem komerčních prostor")) {
            assertThat(RentalText.unrelatedTitle(title)).as(title).isTrue();
        }
        assertThat(RentalText.unrelatedTitle("Pronájem bytu 2+kk s garáží")).isFalse();
        assertThat(RentalText.unrelatedTitle("Hledám nájemníka do bytu 2+1")).isFalse();
        assertThat(RentalText.layout("Nabízím zařízený pokoj, 3+1")).isEqualTo("ROOM");
        assertThat(RentalText.layout("Byt 3+1, nejde o spolubydlení")).isEqualTo("3+1");
    }

    @Test void bazosRetainsExplicitNeighbouringCityAndDoesNotInventMissingLocation() {
        var parser = new BazosParser();
        var card = Jsoup.parse("<div class=inzeratylok>Starý Kolín<br>281 23</div>");
        assertThat(parser.cardLocality(card, "10 minut od Kolína")).isEqualTo("Starý Kolín");
        assertThat(parser.cardLocality(Jsoup.parse(""), "Pronájem bytu 2+1")).isEmpty();
        assertThat(parser.cardLocality(Jsoup.parse("<div class=inzeratylok>Praha 10<br>100 00</div>"), ""))
                .isEqualTo("Praha 10");
    }

    @Test void weeklyRateNeverBecomesAnUnpricedApartment() {
        var doc = Jsoup.parse("""
                <article><a href="/nemovitosti-byty-domy/123"><h2>Byt 2+kk, Praha</h2></a>
                <span>5500 Kč / týden</span></article>
                """);
        assertThat(new BezrealitkyParser().parsePage(doc, new HashSet<>())).isEmpty();
    }

    @Test void parsesPriceWithoutJoiningDistrictOrArea() {
        for (String amount : List.of("15 000 Kč", "15000 Kč", "15.000 CZK", "15 000 KČ", "15 000 Kc")) {
            assertThat(RentalText.price("Praha 4 " + amount + " + 3 000 Kč")).isEqualTo(15000);
        }
        assertThat(RentalText.price("Praha 10, 52 m², 300 km")).isZero();
        assertThat(RentalText.price("120000 Kč")).isEqualTo(120000);
    }

    @Test void explicitRoomOffersOverrideTheLayoutOfTheSurroundingFlat() {
        for (String offer : List.of("Pronájem jednoho pokoje v bytě 3+1", "Hledáme spolubydlícího do 3+1",
                "Nabízím k pronájmu samostatný neprůchozí pokoj", "Pronajímám pokoj", "Nabízíme spolubydlení")) {
            assertThat(RentalText.layout(offer)).as(offer).isEqualTo("ROOM");
            assertThat(RentalText.layout("Byt 3+1", offer)).as(offer).isEqualTo("ROOM");
        }
    }

    @Test void roomDescriptionsAndSharingConditionsDoNotTurnFlatsIntoRooms() {
        for (String description : List.of("obývací pokoj v bytě", "dětský pokoj v bytě", "není to spolubydlení",
                "vhodné i pro spolubydlení", "spolubydlení není možné", "bez spolubydlení", "nejde o pronájem pokoje")) {
            assertThat(RentalText.layout("Byt 2+kk, " + description)).as(description).isEqualTo("2+kk");
        }
    }

    @Test void recognizesApartmentsAndExplicitRoomOffers() {
        assertThat(RentalText.layout("Byt 2 + KK, obývací pokoj a ložnice")).isEqualTo("2+kk");
        assertThat(RentalText.layout("Byt 3kk", "Samostatný pokoj k pronájmu")).isEqualTo("3+kk");
        assertThat(RentalText.layout("Pronájem pokoje v bytě 3+1")).isEqualTo("ROOM");
        assertThat(RentalText.layout("Praha - pokoj v bytě 3+1")).isEqualTo("ROOM");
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
