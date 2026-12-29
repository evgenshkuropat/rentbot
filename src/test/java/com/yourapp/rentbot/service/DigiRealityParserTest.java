package com.yourapp.rentbot.service;

import com.yourapp.rentbot.domain.Region;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DigiRealityParserTest {

    private final DigiRealityParser parser = new DigiRealityParser(600_000);

    @Test
    void rejectsWeeklyPriceAndMissingPriceWithLaterAmount() {
        for (String price : java.util.List.of("4500 Kč / týden", "dohodou, 15000 Kč")) {
            assertThat(parser.parseRss(rss(item(
                    "Pronájem bytu 2+kk, 48 m², Brno",
                    "Cena: " + price + ", Pronajímám svůj byt přímo jako majitel.",
                    "https://www.digireality.cz/inzerat/owner1"
            )))).as(price).isEmpty();
        }
    }

    @Test
    void identifiesRoomInOwnerDescriptionDespiteApartmentHeadline() {
        var rows = parser.parseRss(rss(item(
                "Pronájem bytu 3+1, Brno",
                "Cena: 8500 Kč, Jsem majitel, pronajímám pokoj.",
                "https://www.digireality.cz/inzerat/room"
        )));
        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst().layout()).isEqualTo("ROOM");
    }

    @Test
    void acceptsStrictOwnerRental() {
        var listings = parser.parseRss(rss(item(
                "Pronájem bytu 2+kk, 48 m², Brno",
                "Cena: 18 500 Kč, Pronajímám svůj byt přímo jako majitel, bez provize realitní kanceláři.",
                "https://www.digireality.cz/inzerat/owner1"
        )));

        assertThat(listings).hasSize(1);
        assertThat(listings.getFirst().priceCzk()).isEqualTo(18_500);
        assertThat(listings.getFirst().layout()).isEqualTo("2+kk");
        assertThat(listings.getFirst().photoUrl()).isEqualTo("https://img.example/flat.jpg");
    }

    @Test
    void rejectsAgencyAndExistingBezrealitkySource() {
        String agency = item(
                "Pronájem bytu 1+kk, Praha",
                "Cena: 15 000 Kč, V zastoupení majitele. Provize RK činí jeden nájem.",
                "https://www.digireality.cz/inzerat/agency"
        );
        String duplicate = item(
                "Pronájem bytu 1+1, Zlín | Bezrealitky",
                "Cena: 13 000 Kč, Pronajímám svůj byt přímo bez RK.",
                "https://www.digireality.cz/inzerat/duplicate"
        );
        String agencyWordingFromFeed = item(
                "Pronájem bytu 1+kk, Pardubice",
                "Cena: 11 800 Kč, K pronájmu nabízíme byt 1+kk. Naše společnost Vám zprostředkuje prohlídku.",
                "https://www.digireality.cz/inzerat/agency-wording"
        );

        assertThat(parser.parseRss(rss(agency + duplicate + agencyWordingFromFeed))).isEmpty();
    }

    @Test
    void feeAloneAndAgencyClaimsCannotPassOwnerOnlyFeed() {
        for (String description : java.util.List.of("Bez provize", "Bez provize RK",
                "RK nabízí byt přímo od majitele", "Kontaktujte makléře, bez realitky")) {
            assertThat(parser.parseRss(rss(item("Pronájem bytu 2+kk, Brno",
                    "Cena: 18000 Kč, " + description, "https://www.digireality.cz/inzerat/test"))))
                    .as(description).isEmpty();
        }
    }

    @Test
    void returnsOnlyRequestedRegion() {
        var parsed = parser.parseRss(rss(item(
                "Pronájem bytu 2+kk, Brno",
                "Cena: 18 500 Kč, Pronajímám svůj byt přímo jako majitel.",
                "https://www.digireality.cz/inzerat/brno"
        )));

        Region brno = region("BRNO", "Brno");
        Region praha = region("PRAHA", "Praha");

        var rows = parser.toListingsForRegion(parsed, brno);
        assertThat(rows).hasSize(1);
        var row = rows.getFirst();
        assertThat(OwnerSignalDetector.visibleSource(row.source())).isEqualTo("DigiReality");
        assertThat(OwnerSignalDetector.isPossibleOwnerListing(row)).isTrue();
        assertThat(OwnerSignalDetector.isVerifiedOwnerListing(row)).isFalse();
        var counts = com.yourapp.rentbot.service.dto.ListingSourceCounts.from(rows);
        assertThat(counts.digireality()).isOne();
        assertThat(counts.possibleOwner()).isOne();
        assertThat(counts.verifiedOwner()).isZero();
        assertThat(parser.toListingsForRegion(parsed, praha)).isEmpty();
    }

    @Test
    void sharesRssAcrossCitiesAndDoesNotRenewStaleTimestamp() throws Exception {
        var now = new java.util.concurrent.atomic.AtomicLong(1);
        var response = org.mockito.Mockito.mock(org.jsoup.Connection.Response.class);
        org.mockito.Mockito.when(response.statusCode()).thenReturn(200);
        String xml = rss(item("Pronajem bytu 2+kk, Brno",
                "Cena: 18 500 K\u010d, Pronaj\u00edm\u00e1m sv\u016fj byt p\u0159\u00edmo jako majitel.", "https://www.digireality.cz/inzerat/test"));
        org.mockito.Mockito.when(response.bodyAsBytes()).thenReturn(xml.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        class Stub extends DigiRealityParser {
            int requests;
            Stub() { super(600_000, 21_600_000, now::get); }
            @Override org.jsoup.Connection.Response executeRssRequest() throws java.io.IOException {
                if (++requests > 1) throw new java.io.IOException("offline");
                return response;
            }
        }
        Stub stub = new Stub();
        var logger = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger(DigiRealityParser.class);
        var appender = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        appender.start(); logger.addAppender(appender);
        try {
            assertThat(stub.fetchListings(region("BRNO", "Brno"))).hasSize(1);
            stub.fetchListings(region("PRAHA", "Praha"));
            assertThat(stub.requests).isEqualTo(1);
            now.addAndGet(600_000);
            assertThat(stub.fetchListings(region("BRNO", "Brno"))).hasSize(1);
            stub.fetchListings(region("PRAHA", "Praha"));
            assertThat(stub.requests).isEqualTo(2);
            now.addAndGet(3_000_000);
            assertThat(stub.fetchListings(region("BRNO", "Brno"))).isEmpty();
            assertThat(appender.list.stream().map(ch.qos.logback.classic.spi.ILoggingEvent::getFormattedMessage)
                    .filter(message -> message.contains("status=fresh"))).hasSize(1);
            assertThat(appender.list.stream().map(ch.qos.logback.classic.spi.ILoggingEvent::getFormattedMessage))
                    .anyMatch(message -> message.contains("status=stale_cache"))
                    .anyMatch(message -> message.contains("status=unavailable"));
        } finally { logger.detachAppender(appender); appender.stop(); }
    }

    @Test
    void sharesFailureBackoffEvenWithoutAnySuccessfulFeed() throws Exception {
        var now = new java.util.concurrent.atomic.AtomicLong(1);
        class Stub extends DigiRealityParser {
            int requests;
            Stub() { super(600_000, 21_600_000, now::get); }
            @Override org.jsoup.Connection.Response executeRssRequest() throws java.io.IOException {
                requests++; throw new java.io.IOException("offline");
            }
        }
        Stub stub = new Stub();
        assertThat(stub.fetchListings(region("BRNO", "Brno"))).isEmpty();
        assertThat(stub.fetchListings(region("PRAHA", "Praha"))).isEmpty();
        assertThat(stub.requests).isEqualTo(1);
        now.addAndGet(120_000);
        stub.fetchListings(region("BRNO", "Brno"));
        assertThat(stub.requests).isEqualTo(2);
    }

    private static Region region(String code, String title) {
        Region region = new Region();
        region.setCode(code);
        region.setTitle(title);
        return region;
    }

    private static String rss(String items) {
        return "<rss version=\"2.0\"><channel>" + items + "</channel></rss>";
    }

    private static String item(String title, String description, String link) {
        return "<item><title><![CDATA[" + title + "]]></title>"
                + "<link>" + link + "</link>"
                + "<description><![CDATA[" + description + "]]></description>"
                + "<pubDate>Fri, 11 Sep 2026 12:24:34 GMT</pubDate>"
                + "<enclosure type=\"image/jpeg\" url=\"https://img.example/flat.jpg\"/>"
                + "</item>";
    }
}
