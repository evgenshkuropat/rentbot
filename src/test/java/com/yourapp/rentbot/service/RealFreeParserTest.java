package com.yourapp.rentbot.service;

import com.yourapp.rentbot.domain.Region;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import java.io.IOException;
import java.util.HashSet;
import static org.assertj.core.api.Assertions.assertThat;

class RealFreeParserTest {
    @Test
    void parsesPricesLayoutsAndLazyImagesAndDeduplicatesLinks() {
        String card = card("/inzerat/flat", "Praha – Vinohrady", "Pronájem bytu 2 + kk", "18&#8239;500 Kč / měsíc");
        var rows = new RealFreeParser().parsePage(Jsoup.parse(card + card, "https://realfree.cz"), "praha", new HashSet<>());
        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst().priceCzk()).isEqualTo(18500);
        assertThat(rows.getFirst().layout()).isEqualTo("2+kk");
        assertThat(rows.getFirst().photoUrl()).isEqualTo("https://realfree.cz/photo.jpg");
    }

    @Test
    void rejectsOtherCitiesDistrictsUnknownPricesAndExternalLinks() {
        String html = card("/inzerat/1", "Brno", "Byt 2+kk", "15000 Kč")
                + card("/inzerat/2", "Praha-východ", "Byt 2+kk", "15000 Kč")
                + card("/inzerat/3", "Praha", "Byt 2+kk", "Dohodou")
                + card("https://external.invalid/inzerat/4", "Praha", "Byt 2+kk", "15000 Kč");
        assertThat(new RealFreeParser().parsePage(Jsoup.parse(html, "https://realfree.cz"), "praha", new HashSet<>())).isEmpty();
    }

    @Test
    void supportsAdditionalCitiesAndCachesWholePaginatedSearch() {
        class Stub extends RealFreeParser {
            int calls;
            @Override Document loadDocument(String url) {
                calls++;
                String html = card("/inzerat/" + calls, "Kolín", "Garsonka", "12.000 CZK");
                if (calls == 1) html += "<a href='?page=2'>Next</a>";
                return Jsoup.parse(html, url);
            }
        }
        Stub parser = new Stub();
        Region region = new Region(); region.setCode("KOLIN"); region.setTitle("Kolín");
        var first = parser.fetchListings(region);
        assertThat(first).hasSize(2).allSatisfy(row -> assertThat(row.layout()).isEqualTo("1+kk"));
        assertThat(parser.fetchListings(region)).isEqualTo(first);
        assertThat(parser.calls).isEqualTo(2);
    }

    @Test
    void retainsEarlierPagesWhenNextPageFailsAndPausesRetries() {
        class Stub extends RealFreeParser {
            int calls;
            @Override Document loadDocument(String url) throws IOException {
                if (++calls > 1) throw new IOException("HTTP 429");
                return Jsoup.parse(card("/inzerat/1", "Praha", "Pokoj k pronájmu", "9000 Kč")
                        + "<a href='?page=2'>Next</a>", url);
            }
        }
        Stub parser = new Stub();
        Region region = new Region(); region.setCode("PRAHA");
        var partial = parser.fetchListings(region);
        assertThat(partial).hasSize(1);
        assertThat(parser.fetchListings(region)).isEqualTo(partial);
        assertThat(parser.calls).isEqualTo(2);
    }

    @Test
    void missingCityCatalogDoesNotPauseOtherCities() {
        class Stub extends RealFreeParser {
            int calls;
            @Override Document loadDocument(String url) throws IOException {
                calls++;
                if (url.contains("kolin")) throw new org.jsoup.HttpStatusException("Not found", 404, url);
                return Jsoup.parse(card("/inzerat/1", "Praha", "Byt 2+kk", "15000 Kč"), url);
            }
        }
        Stub parser = new Stub();
        Region kolin = new Region(); kolin.setCode("KOLIN");
        Region praha = new Region(); praha.setCode("PRAHA");
        assertThat(parser.fetchListings(kolin)).isEmpty();
        assertThat(parser.fetchListings(praha)).hasSize(1);
        assertThat(parser.calls).isEqualTo(2);
    }

    @Test
    void parsesObservedSvitavyCardAndIgnoresNavigationCards() throws Exception {
        try (var stream = getClass().getResourceAsStream("/fixtures/realfree-svitavy-card.html")) {
            assertThat(stream).isNotNull();
            var doc = Jsoup.parse(stream, "UTF-8", "https://realfree.cz/pronajem-bytu-svitavy");
            var rows = new RealFreeParser().parsePage(doc, "svitavy", new HashSet<>());
            assertThat(rows).hasSize(1);
            assertThat(rows.getFirst().layout()).isEqualTo("2+kk");
            assertThat(rows.getFirst().priceCzk()).isEqualTo(11000);
            assertThat(rows.getFirst().locality()).isEqualTo("Svitavy");
        }
    }

    @Test
    void supportsCompactLayoutsWithoutInferringThemFromAreaOrPrice() {
        assertThat(RealFreeParser.extractLayout("Byt 2kk, 50 m2")).isEqualTo("2+kk");
        assertThat(RealFreeParser.extractLayout("Byt 3 KK")).isEqualTo("3+kk");
        assertThat(RealFreeParser.extractLayout("Byt 2+1")).isEqualTo("2+1");
        assertThat(RealFreeParser.extractLayout("Pronájem Ostrava 50 m2 za 14000 Kč")).isNull();
    }

    @Test
    void cachedCatalogDropsClosedFlatUntilDetailStatusExpires() {
        var now = new java.util.concurrent.atomic.AtomicLong(1);
        class Stub extends RealFreeParser {
            boolean offline;
            int details;
            Stub() { super(now::get); }
            @Override Document loadDocument(String url) throws java.io.IOException {
                if (url.contains("/inzerat/")) {
                    details++;
                    return Jsoup.parse("<h1>Byt 2+kk</h1><div class=param-item>Dispozice</div>"
                            + (details == 1 ? "<div role=alert>Inzerát již není aktuální</div>" : ""), url);
                }
                if (offline) throw new java.io.IOException("offline");
                return Jsoup.parse(card("/inzerat/flat", "Ostrava", "Byt 2+kk", "14000 Kč"), url);
            }
        }
        var parser = new Stub();
        Region region = new Region();
        region.setCode("OSTRAVA");
        var flat = parser.fetchListings(region).getFirst();
        assertThat(parser.availabilityFor(flat)).isEqualTo(RealFreeParser.Availability.INACTIVE);
        assertThat(parser.fetchListings(region)).isEmpty();
        parser.offline = true;
        now.addAndGet(600_000);
        assertThat(parser.fetchListings(region)).isEmpty();
        assertThat(parser.fetchListings(region)).isEmpty();
        assertThat(parser.details).isOne();
        parser.offline = false;
        now.addAndGet(3_000_000);
        assertThat(parser.fetchListings(region)).hasSize(1);
        assertThat(parser.availabilityFor(flat)).isEqualTo(RealFreeParser.Availability.ACTIVE);
        assertThat(parser.details).isEqualTo(2);
    }

    @Test
    void usesDetailParametersForMissingLayoutAndRejectsExpiredDetail() {
        class Stub extends RealFreeParser {
            int details;
            @Override Document loadDocument(String url) {
                if (url.contains("/inzerat/")) {
                    details++;
                    return Jsoup.parse("<h1>Pronájem Ostrava</h1><div class='param-item'>"
                            + "<div class='param-label'>Dispozice</div><div class='param-value'>2+1</div></div>"
                            + (url.endsWith("expired") ? "<h3>Inzerát již není aktuální</h3>" : ""), url);
                }
                return Jsoup.parse(card("/inzerat/active", "Ostrava", "Pronájem Ostrava", "14000 Kč")
                        + card("/inzerat/expired", "Ostrava", "Pronájem Ostrava", "14000 Kč"), url);
            }
        }
        Stub parser = new Stub();
        Region region = new Region(); region.setCode("OSTRAVA");
        var rows = parser.fetchListings(region);
        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst().layout()).isEqualTo("2+1");
        assertThat(rows.getFirst().link()).endsWith("/active");
        assertThat(parser.details).isEqualTo(2);
    }

    @Test
    void limitsDetailRequestsAndNeverAssignsRequestedCityToBlankLocality() {
        class Stub extends RealFreeParser {
            int details;
            @Override Document loadDocument(String url) {
                if (url.contains("/inzerat/")) { details++; return Jsoup.parse("<h1>Pronájem</h1>", url); }
                StringBuilder html = new StringBuilder(card("/inzerat/blank", "", "Pronájem", "14000 Kč"));
                for (int i = 0; i < 6; i++) html.append(card("/inzerat/" + i, "Ostrava", "Pronájem", "14000 Kč"));
                return Jsoup.parse(html.toString(), url);
            }
        }
        Stub parser = new Stub();
        Region region = new Region(); region.setCode("OSTRAVA");
        assertThat(parser.fetchListings(region)).isEmpty();
        assertThat(parser.details).isEqualTo(3);
    }

    private static String card(String href, String locality, String title, String price) {
        return "<a class='rf-card' href='" + href + "'><h2>" + title + "</h2>"
                + "<p><i class='fa-map-marker-alt'></i>" + locality + "</p>"
                + "<div class='font-bold'>" + price + "</div><img data-src='/photo.jpg'></a>";
    }
}
