package com.yourapp.rentbot.service;

import com.yourapp.rentbot.domain.Region;
import com.yourapp.rentbot.domain.UserFilter;
import com.yourapp.rentbot.repo.UserFilterRepo;
import com.yourapp.rentbot.service.dto.ListingDto;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ParserServiceSourcesTest {
    @Mock SrealityParser sreality;
    @Mock IdnesParser idnes;
    @Mock RealFreeParser realfree;
    @Mock BezrealitkyParser bezrealitky;
    @Mock BazosParser bazos;
    @Mock DigiRealityParser digi;
    @Mock OwnerListingService owners;
    @Mock UserFilterRepo users;
    @Mock PremiumService premium;

    @Test void excludesRequestsBeforeTheyCanReplaceRentalOffers() throws Exception {
        var filter = filter("PRAHA", "Praha");
        var request = identityRow("want", "Praha 5", "2+kk", "Hledám byt 2+kk");
        var office = identityRow("office", "Praha 5", "2+kk", "Pronájem kanceláře 2+kk");
        var flat = identityRow("flat", "Praha 5", "2+kk", "Pronájem bytu 2+kk");
        when(bazos.fetchForCache(filter.getRegion())).thenReturn(List.of(request, office, flat));
        var parser = service(false, false);
        assertThat(parser.fetchListingsForFilter(filter)).containsExactly(flat);
    }

    @Test void streetNameFragmentsDoNotProveDistrictMembership() {
        var parser = service(false, false);
        var filter = filter("PRAHA", "Praha");
        var group = new com.yourapp.rentbot.domain.RegionGroup();
        group.setCode("PRAHA_1_3");
        filter.setRegionGroup(group);
        var correct = row("A", "Praha - Vinohrady", 15000);
        var rows = List.of(correct, row("B", "Vinohradyská, Praha", 15000),
                row("C", "Praha - Žižkovská", 15000));
        assertThat(parser.filterForUser(rows, filter)).containsExactly(correct);
        assertThat(parser.filterForScheduler(rows, filter).listings()).containsExactly(correct);
    }

    @Test
    void manualAndScheduledSearchSeparateRoomsFlatsAndLargeLayouts() {
        var parser = service(true, true);
        var filter = filter("PRAHA", "Praha");
        var room = identityRow("a", "Praha 2", RentalText.layout("3+1", "Pronajímám pokoj"), "3+1");
        var one = identityRow("b", "Praha 2", "1+kk", "Byt 1+kk");
        var two = identityRow("c", "Praha 2", "2 KK", "Byt 2kk");
        var three = identityRow("d", "Praha 2", "3+1", "Byt 3+1");
        var large = identityRow("e", "Praha 2", "5+2", "Byt 5+2");
        var rows = List.of(room, one, two, three, large,
                identityRow("f", "Praha 2", "4+1000", "Cena"), identityRow("g", "Praha 2", null, "Byt"));
        java.util.Map.of("ROOM", room, "1", one, "2", two, "3", three, "4", large).forEach((category, expected) -> {
            filter.setLayout(category);
            assertThat(parser.filterForUser(rows, filter)).as(category).containsExactly(expected);
            assertThat(parser.filterForScheduler(rows, filter).listings()).as(category).containsExactly(expected);
        });
    }

    @Test
    void ownerFormCategoriesMatchOnlyTheRequestedLayoutInBothSearches() {
        var repo = mock(com.yourapp.rentbot.repo.OwnerListingRepo.class);
        var ownerService = new OwnerListingService(repo);
        var input = new OwnerListingInputParser(null);
        var parser = service(true, true);
        var filter = filter("PRAHA", "Praha");
        var row = new com.yourapp.rentbot.domain.OwnerListing();
        row.setTitle("Byt");
        row.setDescription("x".repeat(2000));
        row.setContact("@test_owner");
        row.setLocality("Praha 2");
        row.setPriceCzk(15000);
        when(repo.findByRegionAndStatus(any(), any())).thenReturn(List.of(row));
        for (String layout : List.of("1+kk", "2+1", "3+kk", "4+1", "pokoj")) {
            row.setLayout(input.layout(layout));
            var rows = ownerService.fetchApprovedListings(filter.getRegion());
            assertThat(rows.getFirst().title()).isEqualTo("Byt");
            assertThat(rows.getFirst().ownerContact()).isEqualTo("@test_owner");
            for (String category : List.of("1", "2", "3", "4", "ROOM")) {
                filter.setLayout(category);
                int expected = category.equals(row.getLayout()) ? 1 : 0;
                assertThat(parser.filterForUser(rows, filter)).hasSize(expected);
                assertThat(parser.filterForScheduler(rows, filter).listings()).hasSize(expected);
            }
        }
        filter.setLayout("2");
        row.setLayout("2+1");
        assertThat(parser.filterForUser(ownerService.fetchApprovedListings(filter.getRegion()), filter)).hasSize(1);
    }

    @Test
    void fifthUnseenListingSurvivesDiversificationAcrossSentSources() {
        var rows = new java.util.ArrayList<ListingDto>();
        for (String source : List.of("Sreality", "Bezrealitky", "RealFree", "Bazos", "iDNES")) {
            for (int i = 0; i < 5; i++) {
                rows.add(new ListingDto("Byt", 15000, "https://example.test/" + source + i,
                        "2+kk", "Praha", null, source, null));
            }
        }
        var sent = rows.stream().skip(5).map(ListingDto::link).collect(java.util.stream.Collectors.toSet());
        var result = service(true, true).filterForScheduler(rows, filter("PRAHA", "Praha"), sent);
        assertThat(result.listings()).hasSize(20);
        assertThat(result.listings().subList(0, 5)).containsExactlyInAnyOrderElementsOf(rows.subList(0, 5));
        assertThat(result.stats().filteredBaseSources().total()).isEqualTo(25);
    }

    @Test
    void fullUnseenPageKeepsSourceDiversityAndExcludesSentLinks() {
        var rows = new java.util.ArrayList<ListingDto>();
        for (int i = 0; i < 21; i++) {
            rows.add(new ListingDto("Byt", 15000, "https://example.test/" + i,
                    "2+kk", "Praha", null, "Sreality", null));
        }
        var other = row("Bazos", "Praha", 15000);
        var old = row("RealFree", "Praha", 15000);
        rows.add(other);
        rows.add(old);
        var result = service(true, true).filterForScheduler(rows, filter("PRAHA", "Praha"), java.util.Set.of(old.link()));
        assertThat(result.listings()).hasSize(20).doesNotContain(old);
        assertThat(result.listings().subList(0, 5)).contains(other);
    }

    @Test
    void unseenListingCannotBeHiddenBehindTwentyAlreadySentListings() {
        var filter = filter("PRAHA", "Praha");
        var rows = java.util.stream.IntStream.range(0, 21).mapToObj(i ->
                new ListingDto("Byt 2+kk", 15000, "https://example.test/" + i, "2+kk", "Praha", null,
                        "Sreality", LocalDateTime.now())).toList();
        var sent = rows.subList(0, 20).stream().map(ListingDto::link).collect(java.util.stream.Collectors.toSet());
        var result = service(true, true).filterForScheduler(rows, filter, sent);
        assertThat(result.listings()).hasSize(20).contains(rows.get(20));
        assertThat(result.listings().getFirst()).isEqualTo(rows.get(20));
        assertThat(result.stats().filteredBaseSources().total()).isEqualTo(21);
    }

    @Test
    void includesBothSourcesAndRecordsRealFreeCount() throws Exception {
        UserFilter filter = filter("PRAHA", "Praha");
        ListingDto first = row("iDNES", "Praha, Dlouha", 15000);
        ListingDto second = row("RealFree", "Praha, Kratka", 17000);
        when(idnes.fetchListings(filter.getRegion(), null)).thenReturn(List.of(first));
        when(realfree.fetchListings(filter.getRegion())).thenReturn(List.of(second));
        ParserService service = service(true, true);
        assertThat(service.fetchListingsForFilter(filter)).contains(first, second);
        assertThat(service.getLastRunStats().realfreeRaw()).isEqualTo(1);
        assertThat(service.getLastRunStats().idnesRaw()).isEqualTo(1);
    }

    @Test
    void idnesFailureDoesNotDiscardRealFreeListings() throws Exception {
        UserFilter filter = filter("PRAHA", "Praha");
        ListingDto listing = row("RealFree", "Praha", 15000);
        when(idnes.fetchListings(filter.getRegion(), null)).thenThrow(new IOException("Unavailable"));
        when(realfree.fetchListings(filter.getRegion())).thenReturn(List.of(listing));
        assertThat(service(true, true).fetchListingsForFilter(filter)).contains(listing);
    }

    @Test
    void respectsBothDisableFlags() throws Exception {
        service(false, false).fetchListingsForFilter(filter("PRAHA", "Praha"));
        verifyNoInteractions(idnes, realfree);
    }

    @Test
    void possibleOwnerMarkerDoesNotBypassCityFilter() {
        UserFilter filter = filter("KOLIN", "Kolin");
        assertThat(service(true, true).filterForUser(
                List.of(row("RealFree|possible-owner", "Brno", 15000)), filter)).isEmpty();
    }

    @Test
    void appliesSameCityScopeToEverySourceIncludingOwners() {
        for (String source : List.of("Sreality", "iDNES", "Bezrealitky", "Bazos", "DigiReality", "RealFree", "Owner", "Sreality|possible-owner")) {
            UserFilter filter = filter("HODONIN", "Hodonin");
            ParserService parser = service(true, true);
            assertThat(parser.filterForUser(List.of(row(source, "Zdanice", 15000)), filter)).as(source).isEmpty();
            assertThat(parser.filterForUser(List.of(row(source, "Hodonin, Dlouha", 15000)), filter)).as(source).hasSize(1);
            assertThat(parser.filterForUser(List.of(row(source, "Zdanice, okres Hodonin", 15000)), filter)).as(source).isEmpty();
        }
    }

    @Test
    void realFreeEmptyFallbackDoesNotDelayRecoveryInAnotherCity() throws Exception {
        var now = new java.util.concurrent.atomic.AtomicLong(1);
        realfree = spy(new RealFreeParser(now::get));
        doThrow(new IOException("timeout")).doAnswer(call -> org.jsoup.Jsoup.parse(
                "<a class='rf-card' href='/inzerat/1'><h2>Byt 2+kk</h2>"
                        + "<p><i class='fa-map-marker-alt'></i>Praha</p><div class='font-bold'>15000 Kč</div></a>",
                (String) call.getArgument(0))).when(realfree).loadDocument(anyString());
        var parser = service(false, true);
        var praha = filter("PRAHA", "Praha");
        parser.fetchListingsForFilter(filter("BRNO", "Brno"));
        now.addAndGet(899_999);
        assertThat(parser.fetchListingsForFilter(praha)).isEmpty();
        verify(realfree, times(1)).loadDocument(anyString());
        now.incrementAndGet();
        assertThat(parser.fetchListingsForFilter(praha)).hasSize(1);
        verify(realfree, times(2)).loadDocument(anyString());
    }

    @Test
    void idnesFailureDoesNotRenewTheTenMinuteCache() throws Exception {
        var now = new java.util.concurrent.atomic.AtomicLong(1);
        idnes = spy(new IdnesParser(now::get));
        String url = "https://reality.idnes.cz/s/pronajem/byty/praha/";
        var page = org.jsoup.Jsoup.parse("<article><a href='/detail/pronajem/byt/praha/1'>"
                + "<h2>Pronájem bytu 2+kk</h2></a><p>Praha 5</p><div>15000 Kč</div></article>", url);
        doReturn(page).doThrow(new IOException("timeout")).doReturn(org.jsoup.Jsoup.parse("", url))
                .when(idnes).loadDocument(anyString(), anyInt());
        var parser = service(true, false);
        var praha = filter("PRAHA", "Praha");
        assertThat(parser.fetchListingsForFilter(praha)).hasSize(1);
        now.addAndGet(600_000);
        assertThat(parser.fetchListingsForFilter(praha)).hasSize(1);
        now.addAndGet(119_999);
        assertThat(parser.fetchListingsForFilter(praha)).hasSize(1);
        verify(idnes, times(2)).loadDocument(anyString(), anyInt());
        now.incrementAndGet();
        assertThat(parser.fetchListingsForFilter(praha)).isEmpty();
        verify(idnes, times(3)).loadDocument(anyString(), anyInt());
    }

    @Test
    void bazosRetriesPartialRegionWhenNextCycleRestoresBudget() throws Exception {
        bazos = spy(new BazosParser());
        var response = mock(org.jsoup.Connection.Response.class);
        when(response.bodyAsBytes()).thenReturn(
                "<a href='/inzerat/1'>Byt 2+kk Praha 15000 Kč</a>".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        doReturn(response).when(bazos).executeRequest(anyString());
        var parser = service(false, false);
        var praha = filter("PRAHA", "Praha");
        assertThat(parser.fetchListingsForFilter(praha)).hasSize(1);
        assertThat(parser.fetchListingsForFilter(praha)).hasSize(1);
        verify(bazos, times(1)).executeRequest(anyString());
        parser.resetBazosRateLimitCycle();
        assertThat(parser.fetchListingsForFilter(praha)).hasSize(1);
        verify(bazos, times(2)).executeRequest(anyString());
    }

    @Test
    void independentSourcesOverlapButMergeInStableOrder() throws Exception {
        var filter = filter("PRAHA", "Praha");
        var region = filter.getRegion();
        var bothStarted = new java.util.concurrent.CountDownLatch(2);
        var first = row("Sreality", "Praha", 15000);
        var second = row("Bezrealitky", "Praha", 16000);
        when(sreality.fetchListings(eq("PRAHA"), any())).thenAnswer(call -> {
            bothStarted.countDown();
            assertThat(bothStarted.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            return List.of(first);
        });
        when(bezrealitky.fetchListings(region)).thenAnswer(call -> {
            bothStarted.countDown();
            assertThat(bothStarted.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            return List.of(second);
        });
        var parser = service(false, false);
        assertThat(parser.fetchListingsForFilter(filter)).containsExactly(first, second);
        assertThat(parser.fetchListingsForFilter(filter)).containsExactly(first, second);
        verify(sreality).fetchListings(eq("PRAHA"), any());
        verify(bezrealitky).fetchListings(region);
    }

    @Test
    void simultaneousSourceFailuresPreserveWorkingSourceAndAllowRecovery() throws Exception {
        var filter = filter("PRAHA", "Praha");
        var region = filter.getRegion();
        var working = row("Bezrealitky", "Praha", 16000);
        var restored = row("RealFree", "Praha", 19000);
        when(sreality.fetchListings(eq("PRAHA"), any())).thenThrow(new IOException("timeout"));
        when(idnes.fetchListings(region, null)).thenThrow(new IOException("offline"));
        when(realfree.fetchListings(region)).thenThrow(new IllegalStateException("offline"))
                .thenReturn(List.of(restored));
        when(bezrealitky.fetchListings(region)).thenReturn(List.of(working));
        var parser = service(true, true);
        assertThat(parser.fetchListingsForFilter(filter)).containsExactly(working);
        assertThat(parser.fetchListingsForFilter(filter)).containsExactlyInAnyOrder(working, restored);
        verify(bezrealitky).fetchListings(region);
    }

    @Test
    void failedParallelSourceDoesNotDiscardOtherResults() throws Exception {
        var filter = filter("PRAHA", "Praha");
        var other = row("Bezrealitky", "Praha", 16000);
        when(sreality.fetchListings(eq("PRAHA"), any())).thenThrow(new IOException("timeout"));
        when(bezrealitky.fetchListings(filter.getRegion())).thenReturn(List.of(other));
        var parser = service(false, false);
        assertThat(parser.fetchListingsForFilter(filter)).containsExactly(other);
        assertThat(parser.getLastRunStats().srealityRaw()).isZero();
    }

    @Test
    void repeatedRegionalCollectionsShareExternalResultsButRefreshOwnerListings() throws Exception {
        UserFilter filter = filter("PRAHA", "Praha");
        idnes = spy(new IdnesParser());
        realfree = spy(new RealFreeParser());
        doAnswer(call -> org.jsoup.Jsoup.parse("", (String) call.getArgument(0)))
                .when(idnes).loadDocument(anyString(), anyInt());
        doAnswer(call -> org.jsoup.Jsoup.parse("", (String) call.getArgument(0)))
                .when(realfree).loadDocument(anyString());
        ParserService parser = service(true, true);
        parser.fetchListingsForFilter(filter);
        parser.fetchListingsForFilter(filter);
        verify(sreality, times(1)).fetchListings(eq("PRAHA"), any());
        verify(idnes, times(1)).loadDocument(anyString(), anyInt());
        verify(bezrealitky, times(1)).fetchListings(filter.getRegion());
        verify(realfree, times(1)).loadDocument(anyString());
        verify(bazos, times(1)).fetchForCache(filter.getRegion());
        verify(owners, times(2)).fetchApprovedListings(filter.getRegion());
    }

    @Test
    void logsBazosBudgetReasonInsteadOfAnUnexplainedPause() throws Exception {
        when(bazos.isRateLimitedForCurrentCycle()).thenReturn(true);
        when(bazos.currentSkipReason()).thenReturn("request_budget_exhausted_current_cycle");
        var logger = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger(ParserService.class);
        var appender = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        appender.start(); logger.addAppender(appender);
        try {
            service(false, false).fetchListingsForFilter(filter("PRAHA", "Praha"));
            assertThat(appender.list.stream().map(ch.qos.logback.classic.spi.ILoggingEvent::getFormattedMessage))
                    .anyMatch(message -> message.contains("reason=request_budget_exhausted_current_cycle")
                            && message.contains("cooldownRemainingSeconds=0"));
            verify(bazos, never()).fetchForCache(any());
        } finally { logger.detachAppender(appender); appender.stop(); }
    }

    @Test
    void signatureDoesNotMergeDifferentHousesLayoutsAreasOrIncompleteAddresses() {
        ParserService parser = service(false, false);
        var base = identityRow("1", "Praha, Dlouha 12", "2+kk", "Byt 2+kk 50 m2");
        for (var other : List.of(
                identityRow("2", "Praha, Dlouha 14", "2+kk", "Byt 2+kk 50 m2"),
                identityRow("3", "Praha, Dlouha 12", "1+kk", "Byt 1+kk 50 m2"),
                identityRow("4", "Praha, Dlouha 12", "2+kk", "Byt 2+kk 60 m2"),
                identityRow("5", "Praha, Dlouha", "2+kk", "Byt 2+kk 50 m2"),
                identityRow("6", "Praha, Dlouha 12", null, "Byt 50 m2"),
                identityRow("7", "Praha, Dlouha 12", "2+kk", "Byt 2+kk"),
                identityRow("8", "Praha, Dlouha 12/3", "2+kk", "Byt 2+kk 50 m2"))) {
            assertThat(parser.dedupeBySignature(List.of(base, other))).hasSize(2);
        }
        assertThat(parser.dedupeBySignature(List.of(
                identityRow("9", "Praha 5, Smichov", "2+kk", "Byt 50 m2"),
                identityRow("10", "Praha 5, Smichov", "2+kk", "Byt 50 m2")))).hasSize(2);
    }

    @Test
    void mergesEquivalentCzechAddressesAcrossSourcesAndKeepsBestCard() {
        var parser = service(false, false);
        var first = identityRow("1", "Praha 1, Dlouhá 12 / 3", "2 + kk", "Byt 50,5 m²");
        var second = new ListingDto("Pronájem 50.50 m2", 15000, "https://example.test/2",
                "2+KK", "Dlouha 12/3,Praha 1", "photo", "Sreality", null);
        assertThat(parser.dedupeBySignature(List.of(first, second))).containsExactly(second);
        assertThat(parser.dedupeBySignature(List.of(second, first))).containsExactly(second);
    }

    @Test
    void fourSitesShareOneFlatButVerifiedOwnerContactRemainsAvailable() throws Exception {
        var filter = filter("PRAHA", "Praha");
        var region = filter.getRegion();
        var parser = service(true, false);
        var cards = List.of("Sreality", "iDNES", "Bezrealitky", "Bazoš").stream()
                .map(source -> new ListingDto("Pronájem 2+kk, 50 m²", 15000, "https://example.test/" + source,
                        "2+kk", "Dlouhá 12, Praha", "", source, null)).toList();
        var owner = new ListingDto("Byt 50 m2", 15000, "https://example.test/owner", "2+kk",
                "Praha, Dlouha 12", "", "Owner", null, "contact");
        when(sreality.fetchListings(eq("PRAHA"), any())).thenReturn(List.of(cards.get(0)));
        when(idnes.fetchListings(region, null)).thenReturn(List.of(cards.get(1)));
        when(bezrealitky.fetchListings(region)).thenReturn(List.of(cards.get(2)));
        when(bazos.fetchForCache(region)).thenReturn(List.of(cards.get(3)));
        when(owners.fetchApprovedListings(region)).thenReturn(List.of(owner));
        assertThat(parser.fetchListingsForFilter(filter)).containsExactlyInAnyOrder(cards.get(2), owner);
    }

    @Test
    void keepsDifferentFloorsUnitsAndPricesInTheSameBuilding() {
        var parser = service(false, false);
        String address = "Praha, Dlouhá 12";
        var rows = List.of(
                identityRow("1", address, "2+kk", "Byt 50 m², 2. patro"),
                identityRow("2", address, "2+kk", "Byt 50 m², 3. patro"),
                identityRow("3", address, "2+kk", "Byt č. 12, 50 m²"),
                identityRow("4", address, "2+kk", "Byt č. 14, 50 m²"),
                identityRow("5", address, "2+kk", "Byt 50 m²"),
                new ListingDto("Byt 50 m²", 15500, "https://example.test/6", "2+kk", address, "", "iDNES", null));
        assertThat(parser.dedupeBySignature(rows)).containsExactlyElementsOf(rows);
    }

    @Test
    void uncertainEvidenceNeverCombinesDistinctLinks() {
        var parser = service(false, false);
        for (String[] sample : List.of(
                new String[]{"Praha, Dlouhá 12", "ROOM", "Pokoj 15 m²"},
                new String[]{"Praha, Dlouhá 12", "unknown", "Byt 50 m²"},
                new String[]{"Praha, Dlouhá 12", "2+kk", "Byt 0 m²"},
                new String[]{"Praha, Dlouhá 12", "2+kk", "Byt 50 m², terasa 10 m²"},
                new String[]{"Praha, Dlouhá 12", "2+kk", "Byt 1+1 50 m²"},
                new String[]{"Dlouhá 12,", "2+kk", "Byt 50 m²"},
                new String[]{", Dlouhá 12", "2+kk", "Byt 50 m²"},
                new String[]{"Praha 5, Smíchov", "2+kk", "Byt 50 m²"})) {
            var first = identityRow("1", sample[0], sample[1], sample[2]);
            var second = identityRow("2", sample[0], sample[1], sample[2]);
            assertThat(parser.dedupeBySignature(List.of(first, second))).as(sample[2]).containsExactly(first, second);
        }
    }

    @Test
    void signatureMergesOnlyMatchingCompleteEvidence() {
        ParserService parser = service(false, false);
        var first = identityRow("1", "Praha, Dlouha 12/3", "2+kk", "Byt 50 m2");
        var second = identityRow("2", "Praha, Dlouha 12/3", "2+kk", "Pronajem 50.0 m2");
        assertThat(parser.dedupeBySignature(List.of(first, second))).hasSize(1);
    }

    @Test
    void bazosQueuePrioritizesRegionsSkippedByPreviousBudgetAndSharesCache() throws Exception {
        var first = filter("PRAHA", "Praha");
        var second = filter("ZLIN", "Zlin");
        var third = filter("NOVY_JICIN", "Novy Jicin");
        var used = new java.util.concurrent.atomic.AtomicInteger();
        when(bazos.isRateLimitedForCurrentCycle()).thenAnswer(call -> used.get() >= 1);
        when(bazos.fetchForCache(any())).thenAnswer(call -> { used.incrementAndGet(); return List.of(); });
        ParserService parser = service(false, false);
        var regions = List.of(first.getRegion(), second.getRegion(), third.getRegion(), first.getRegion());
        parser.refreshBazosForRegions(regions);
        verify(bazos).fetchForCache(first.getRegion());
        verify(bazos, never()).fetchForCache(second.getRegion());
        used.set(0);
        parser.refreshBazosForRegions(regions);
        verify(bazos).fetchForCache(second.getRegion());
        used.set(0);
        parser.refreshBazosForRegions(regions);
        verify(bazos).fetchForCache(third.getRegion());
        used.set(0);
        parser.refreshBazosForRegions(regions);
        verify(bazos, times(3)).fetchForCache(any());
    }

    @Test
    void fiveSourcesResolveToOneCardRegardlessOfDistrictAndLayoutFormatting() {
        var parser = service(true, true);
        var cards = List.of("Sreality", "iDNES", "Bezrealitky", "Bazoš", "RealFree").stream()
                .map(source -> new ListingDto("Pronájem 2kk, 50,0 m²", 15000, "https://example.test/" + source,
                        source.equals("RealFree") ? "2 KK" : "2+kk",
                        switch (source) {
                            case "Sreality" -> "Praha 10, Dlouhá 12/3";
                            case "iDNES" -> "Dlouha 12 / 3, Praha-10";
                            case "Bezrealitky" -> "Praha10, Dlouhá 12/3";
                            case "Bazoš" -> "Praha – 10, Dlouhá 12/3";
                            default -> "Dlouhá 12/3, Praha 10";
                        }, "", source, null)).toList();
        assertThat(parser.dedupeBySignature(cards)).containsExactly(cards.get(2));
        assertThat(parser.dedupeBySignature(cards.reversed())).containsExactly(cards.get(2));
    }

    @Test
    void preservesConflictingOrAmbiguousEvidence() {
        var parser = service(false, false);
        var base = identityRow("a", "Praha 1, Dlouhá 12", "2+kk", "Byt 50 m²");
        for (String title : List.of("Byt 50 m², patro: 2", "Byt 50 m², podlaží 3",
                "Číslo bytu 8, 50 m²", "Byt 3kk 50 m²", "Byt 45–50 m²",
                "Byt 40 až 50 m²", "Byt 2+kk, balkon 50 m²")) {
            var other = identityRow("b", base.locality(), base.layout(), title);
            assertThat(parser.dedupeBySignature(List.of(base, other))).as(title).hasSize(2);
        }
        for (String locality : List.of("Praha 10, Dlouhá 12", "Praha 1, Dlouhá 12a",
                "Praha 1, Dlouhá 12/1", "Praha 1, Dlouhá 12/2")) {
            var other = identityRow("b", locality, base.layout(), base.title());
            assertThat(parser.dedupeBySignature(List.of(base, other))).as(locality).hasSize(2);
        }
    }

    @Test
    void postalCodesMatchOnlyWithTheSameDigitsAndDistrict() {
        var parser = service(false, false);
        var original = identityRow("a", "Dlouhá 12, 110 00 Praha 1", "2+1", "Byt 2+1 - 50 m²");
        var copy = identityRow("b", "11000 Praha-1, Dlouhá 12", "2+1", "Byt 50 m²");
        var other = identityRow("c", "11001 Praha 1, Dlouhá 12", "2+1", "Byt 50 m²");
        assertThat(parser.dedupeBySignature(List.of(original, copy, other))).containsExactly(original, other);
    }

    @Test
    void keepsDistinctUnitCodesAndFloorSystemsAtOneAddress() {
        var parser = service(false, false);
        var rows = List.of("byt č. A12", "byt č. B12", "byt č. A.01", "byt č. A.02",
                "byt č. 12 A", "byt č. 12 B", "byt č12", "byt č13", "byt č. 12 / 3", "byt č. 12 / 4",
                "1. PP", "2. PP", "1. NP", "1. patro", "přízemí", "")
                .stream().map(detail -> identityRow("id-" + detail, "Praha, Dlouhá 12", "2+kk",
                        "Pronájem 2+kk 50 m², " + detail)).toList();
        assertThat(parser.dedupeBySignature(rows)).containsExactlyElementsOf(rows);
    }

    @Test
    void equivalentCzechUnitAndFloorSpellingsShareOneCard() {
        var parser = service(false, false);
        var rows = List.of("Byt č. A12, 50 m², 2. patro", "Patro: 2, číslo bytu A12, 50 m2",
                "Jednotka č. A12, 2. patře, 50 m²").stream()
                .map(title -> identityRow(title, "Praha 1, Dlouhá 12", "2+kk", title)).toList();
        assertThat(parser.dedupeBySignature(rows)).containsExactly(rows.getFirst());
    }

    @Test
    void ambiguousAreaOrRoomCannotHideAnEntireFlat() {
        var parser = service(false, false);
        var base = identityRow("a", "Praha 1, Dlouhá 12", "2+kk", "Byt 50 m²");
        for (String title : List.of("Pokoj v bytě 2+kk 50 m²", "Spolubydlení v bytě 50 m²",
                "Byt 2+kk s terasou 50 m²", "Byt 2+kk s balkonem 50 m²", "Byt se zahradou 50 m²",
                "Byt 2+kk, cca 50 m²", "Byt 2+kk do 50 m²", "Byt 2+kk, 50 m² terasy")) {
            var other = identityRow("b", base.locality(), base.layout(), title);
            assertThat(parser.dedupeBySignature(List.of(base, other))).as(title).hasSize(2);
        }
    }

    private static ListingDto identityRow(String id, String address, String layout, String title) {
        return new ListingDto(title, 15000, "https://example.test/" + id, layout, address, "", "RealFree", null);
    }

    @Test
    void explicitDistrictWinsAndPriceLimitIncludesExactBudget() {
        var parser = service(true, true);
        var filter = filter("PRAHA", "Praha");
        var group = new com.yourapp.rentbot.domain.RegionGroup();
        group.setCode("PRAHA_7_10");
        filter.setRegionGroup(group);
        filter.setMaxPrice(15000);
        filter.setLayout("2");
        var right = row("A", "Praha10 - Vinohrady", 15000);
        var all = List.of(right, row("B", "Praha 1", 15000), row("C", "Praha 10", 15001),
                row("D", "Praha 10", 0), row("E", "Praha-východ", 12000));
        assertThat(parser.filterForUser(all, filter)).containsExactly(right);
        assertThat(parser.filterForScheduler(all, filter, java.util.Set.of()).listings()).containsExactly(right);
    }

    @Test
    void pragueOuterDistrictNamesAndExplicitNumbersAgreeAcrossSearchModes() {
        var parser = service(true, true);
        var filter = filter("PRAHA", "Praha");
        var group = new com.yourapp.rentbot.domain.RegionGroup();
        filter.setRegionGroup(group);
        group.setCode("PRAHA_11_15");
        var modrany = row("A", "Praha-Modřany", 15000);
        assertThat(parser.filterForUser(List.of(modrany, row("B", "Praha 4 - Modřany", 15000)), filter))
                .containsExactly(modrany);
        var names = List.of("Radotín", "Řepy", "Letňany", "Kbely", "Horní Počernice", "Újezd nad Lesy", "Uhříněves");
        for (int i = 0; i < names.size(); i++) {
            group.setCode(i < 3 ? "PRAHA_16_18" : "PRAHA_19_22");
            var right = row("A", "Praha – " + names.get(i), 15000);
            var rows = List.of(right, row("B", "Praha 9 - Letňany", 15000),
                    row("C", "Praha 110 00", 15000), row("D", "Praha-východ", 15000));
            assertThat(parser.filterForUser(rows, filter)).containsExactly(right);
            assertThat(parser.filterForScheduler(rows, filter).listings()).containsExactly(right);
        }
    }

    @Test
    void districtQualifierDoesNotTurnEastBrnoIntoCenter() {
        var parser = service(true, true);
        var filter = filter("BRNO", "Brno");
        var group = new com.yourapp.rentbot.domain.RegionGroup();
        filter.setRegionGroup(group);
        var rows = List.of(row("A", "Brno-Židenice, okres Brno-město", 15000));
        group.setCode("BRNO_CENTER");
        assertThat(parser.filterForUser(rows, filter)).isEmpty();
        assertThat(parser.filterForScheduler(rows, filter).listings()).isEmpty();
        group.setCode("BRNO_EAST");
        assertThat(parser.filterForUser(rows, filter)).isEqualTo(rows);
        assertThat(parser.filterForScheduler(rows, filter).listings()).isEqualTo(rows);
    }

    @Test
    void brnoDistrictsDoNotOverlapOnPartialName() {
        var parser = service(true, true);
        var filter = filter("BRNO", "Brno");
        var group = new com.yourapp.rentbot.domain.RegionGroup();
        filter.setRegionGroup(group);
        var east = row("A", "Brno - Brněnské Ivanovice", 15000);
        var west = row("B", "Brno-Ivanovice", 15000);
        var center = row("C", "Brno-střed", 15000);
        var south = row("D", "Brno–jih", 15000);
        var rows = List.of(east, west, center, south);
        group.setCode("BRNO_SOUTH");
        assertThat(parser.filterForUser(rows, filter)).containsExactly(south);
        assertThat(parser.filterForScheduler(rows, filter).listings()).containsExactly(south);
        group.setCode("BRNO_WEST");
        assertThat(parser.filterForUser(rows, filter)).containsExactly(west);
        group.setCode("BRNO_EAST");
        assertThat(parser.filterForUser(rows, filter)).containsExactly(east);
        group.setCode("BRNO_CENTER");
        assertThat(parser.filterForUser(rows, filter)).containsExactly(center);
    }

    private ParserService service(boolean idnesEnabled, boolean realfreeEnabled) {
        return new ParserService(sreality, idnes, realfree, bezrealitky, bazos, digi, owners,
                users, premium, idnesEnabled, true, realfreeEnabled);
    }

    private static ListingDto row(String source, String locality, int price) {
        return new ListingDto("Byt 2+kk", price, "https://example.invalid/" + source, "2+kk", locality,
                "", source, LocalDateTime.now());
    }

    private static UserFilter filter(String code, String title) {
        Region region = new Region(); region.setCode(code); region.setTitle(title);
        UserFilter filter = new UserFilter(); filter.setRegion(region); return filter;
    }
}
