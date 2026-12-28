package com.yourapp.rentbot.service;

import com.yourapp.rentbot.domain.Region;
import com.yourapp.rentbot.domain.RegionGroup;
import com.yourapp.rentbot.domain.UserFilter;
import com.yourapp.rentbot.repo.UserFilterRepo;
import com.yourapp.rentbot.service.dto.ListingDto;
import com.yourapp.rentbot.service.dto.ParserRunStats;
import com.yourapp.rentbot.service.dto.ListingSourceCounts;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class ParserService {

    private static final Logger log = LoggerFactory.getLogger(ParserService.class);

    private final SrealityParser srealityParser;
    private final IdnesParser idnesParser;
    private final RealFreeParser realFreeParser;
    private final boolean realFreeEnabled;
    private final BezrealitkyParser bezrealitkyParser;
    private final BazosParser bazosParser;
    private final DigiRealityParser digiRealityParser;
    private final OwnerListingService ownerListingService;
    private final UserFilterRepo userFilterRepo;
    private final PremiumService premiumService;
    private final boolean idnesEnabled;
    private final boolean digiRealityEnabled;

    private final SourceListingCache sourceCache = new SourceListingCache();
    private final Map<String, Long> bazosLastAttempt = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.concurrent.atomic.AtomicLong bazosAttemptSequence = new java.util.concurrent.atomic.AtomicLong();

    private final AtomicReference<ParserRunStats> lastRunStats = new AtomicReference<>(ParserRunStats.empty());

    public ParserService(SrealityParser srealityParser,
                         IdnesParser idnesParser,
                         RealFreeParser realFreeParser,
                         BezrealitkyParser bezrealitkyParser,
                         BazosParser bazosParser,
                         DigiRealityParser digiRealityParser,
                         OwnerListingService ownerListingService,
                         UserFilterRepo userFilterRepo,
                         PremiumService premiumService,
                         @Value("${rentbot.idnes.enabled:${RENTBOT_IDNES_ENABLED:${IDNES_ENABLED:true}}}") boolean idnesEnabled,
                         @Value("${rentbot.digireality.enabled:${RENTBOT_DIGIREALITY_ENABLED:true}}") boolean digiRealityEnabled,
                         @Value("${rentbot.realfree.enabled:true}") boolean realFreeEnabled) {
        this.srealityParser = srealityParser;
        this.idnesParser = idnesParser;
        this.realFreeParser = realFreeParser;
        this.realFreeEnabled = realFreeEnabled;
        this.bezrealitkyParser = bezrealitkyParser;
        this.bazosParser = bazosParser;
        this.digiRealityParser = digiRealityParser;
        this.ownerListingService = ownerListingService;
        this.userFilterRepo = userFilterRepo;
        this.premiumService = premiumService;
        this.idnesEnabled = idnesEnabled;
        this.digiRealityEnabled = digiRealityEnabled;
        log.info("iDNES parser enabled={}", idnesEnabled);
        if (!idnesEnabled) {
            log.info("iDNES disabled by configuration; set RENTBOT_IDNES_ENABLED=true to enable");
        }
        log.info("DigiReality owner parser enabled={}", digiRealityEnabled);
    }

    @Transactional(readOnly = true)
    public List<ListingDto> findNewListings(Long telegramUserId) throws IOException {
        UserFilter filter = userFilterRepo.findFullById(telegramUserId)
                .orElseThrow(() -> new IllegalArgumentException("UserFilter not found: " + telegramUserId));

        List<ListingDto> mainListings = filter.isActive()
                ? filterForUser(fetchListingsForFilter(filter), filter)
                : List.of();

        if (!premiumService.isActive(filter)) {
            return mainListings;
        }

        return premiumService.findActiveSearch(telegramUserId)
                .map(search -> {
                    try {
                        UserFilter premiumFilter = premiumService.asFilter(filter, search);
                        List<ListingDto> premiumListings = filterForUser(fetchListingsForFilter(premiumFilter), premiumFilter);
                        return mergeUnique(premiumListings, mainListings);
                    } catch (IOException e) {
                        log.warn("Manual Premium search failed user={}", telegramUserId, e);
                        return mainListings;
                    }
                })
                .orElse(mainListings);
    }

    private List<ListingDto> mergeUnique(List<ListingDto> first, List<ListingDto> second) {
        Map<String, ListingDto> unique = new LinkedHashMap<>();
        for (ListingDto listing : first) {
            if (listing != null && listing.link() != null && !listing.link().isBlank()) {
                unique.putIfAbsent(listing.link(), listing);
            }
        }
        for (ListingDto listing : second) {
            if (listing != null && listing.link() != null && !listing.link().isBlank()) {
                unique.putIfAbsent(listing.link(), listing);
            }
        }
        return new ArrayList<>(unique.values());
    }

    public List<ListingDto> fetchListingsForFilter(UserFilter filter) throws IOException {

        Region region = filter != null ? filter.getRegion() : null;
        String regionKey = region != null && region.getCode() != null ? region.getCode() : "DEFAULT";

        Integer srealityDistrictId = null;

        if (region != null && region.getCode() != null) {
            srealityDistrictId = SrealityParser.getDistrictId(region.getCode());
        }

        List<ListingDto> all = new ArrayList<>();
        int srealityRaw = 0;
        int idnesRaw = 0;
        int bezrealitkyRaw = 0;
        int bazosRaw = 0;
        int digirealityRaw = 0;
        int realfreeRaw = 0;

        try {

            if (srealityDistrictId != null) {

                List<ListingDto> sreality =
                        sourceCache.get("sreality:" + regionKey, () -> srealityParser.fetchListings(region.getCode(), SrealityParser.getDistrictId(region.getCode())));
                srealityRaw = sreality.size();

                log.info("Sreality listings region={} count={}", regionTitle(region), sreality.size());

                all.addAll(sreality);

            } else {

                log.info("Sreality skipped region={} reason=district_id_is_null", regionTitle(region));
            }

        } catch (Exception e) {
            log.warn("Sreality parser failed region={} error={}", regionTitle(region), e.getMessage());
        }

        if (idnesEnabled) {
            try {
                List<ListingDto> idnes = sourceCache.get("idnes:" + regionKey, () -> idnesParser.fetchListings(region, null));
                idnesRaw = idnes.size();

                log.info("iDNES listings region={} count={}", regionTitle(region), idnes.size());

                all.addAll(idnes);

            } catch (IdnesParser.RateLimitedException e) {
                if (e.isNewCooldown()) {
                    log.warn("iDNES request cooldown activated region={} error={}", regionTitle(region), e.getMessage());
                } else {
                    log.debug("iDNES skipped region={} reason={}", regionTitle(region), e.getMessage());
                }
            } catch (Exception e) {
                log.warn("iDNES parser failed region={} error={}", regionTitle(region), e.getMessage());
            }
        }

        try {
            List<ListingDto> bezrealitky =
                    sourceCache.get("bezrealitky:" + regionKey, () -> bezrealitkyParser.fetchListings(region));
            bezrealitkyRaw = bezrealitky.size();

            log.info("Bezrealitky listings region={} count={}", regionTitle(region), bezrealitky.size());

            all.addAll(bezrealitky);

        } catch (Exception e) {
            log.warn("Bezrealitky parser failed region={} error={}", regionTitle(region), e.getMessage());
        }

        try {
            List<ListingDto> ownerListings = ownerListingService.fetchApprovedListings(region);
            log.info("Owner listings region={} count={}", regionTitle(region), ownerListings.size());
            all.addAll(ownerListings);
        } catch (Exception e) {
            log.warn("Owner listings failed region={} error={}", regionTitle(region), e.getMessage());
        }

        if (digiRealityEnabled) {
            try {
                List<ListingDto> digiReality = digiRealityParser.fetchListings(region);
                digirealityRaw = digiReality.size();
                all.addAll(digiReality);
            } catch (Exception e) {
                log.warn("DigiReality parser failed region={} error={}", regionTitle(region), e.getMessage());
            }
        }

        try {
            List<ListingDto> bazos = sourceCache.get("bazos:" + regionKey, () -> {
                if (bazosParser.isRateLimitedForCurrentCycle()) {
                    String reason = bazosParser.currentSkipReason();
                    long remaining = bazosParser.currentSkipRemainingSeconds();
                    log.info("Bazos skipped region={} reason={} cooldownRemainingSeconds={}", regionTitle(region), reason, remaining);
                    throw new IOException("Bazos requests paused reason=" + reason + " cooldownRemainingSeconds=" + remaining);
                }
                bazosLastAttempt.put(regionKey, bazosAttemptSequence.incrementAndGet());
                return bazosParser.fetchListings(region);
            });
            bazosRaw = bazos.size();
            all.addAll(bazos);
            log.info("Bazos listings region={} count={}", regionTitle(region), bazos.size());

        } catch (Exception e) {
            log.warn("Bazos parser failed region={} error={}", regionTitle(region), e.getMessage());
        }

        if (realFreeEnabled) {
            try {
                List<ListingDto> realfree = sourceCache.get("realfree:" + regionKey, () -> realFreeParser.fetchListings(region));
                realfreeRaw = realfree.size();
                all.addAll(realfree);
            } catch (Exception e) {
                log.warn("RealFree parser failed region={} error={}", regionTitle(region), e.getMessage());
            }
        }

        all = dedupeByLink(all);
        int afterDedupeByLink = all.size();

        int realfreeAfterLink = ListingSourceCounts.from(all).realfree();
        all = dedupeBySignature(all);
        int afterDedupeBySignature = all.size();
        log.info("RealFree pipeline region={} raw={} afterLink={} afterSignature={}", regionTitle(region),
                realfreeRaw, realfreeAfterLink, ListingSourceCounts.from(all).realfree());

        lastRunStats.set(new ParserRunStats(srealityRaw, idnesRaw, bezrealitkyRaw, bazosRaw,
                digirealityRaw, afterDedupeByLink, afterDedupeBySignature, realfreeRaw,
                ListingSourceCounts.empty(), ListingSourceCounts.empty()));

        log.info("All listings region={} count={}", regionTitle(region), all.size());

        return all;
    }

    public List<ListingDto> filterForUser(List<ListingDto> all, UserFilter filter) {
        return filterForUserInternal(all, filter, java.util.Set.of()).listings();
    }

    public FilterResult filterForScheduler(List<ListingDto> all, UserFilter filter) {
        return filterForScheduler(all, filter, java.util.Set.of());
    }

    public FilterResult filterForScheduler(List<ListingDto> all, UserFilter filter, java.util.Set<String> alreadySent) {
        return filterForUserInternal(all, filter, alreadySent);
    }

    private FilterResult filterForUserInternal(List<ListingDto> all, UserFilter filter, java.util.Set<String> alreadySent) {
        if (all == null || all.isEmpty() || filter == null) {
            return new FilterResult(List.of(), lastRunStats.get().withFilterCounts(
                    ListingSourceCounts.empty(), ListingSourceCounts.empty()));
        }

        Region region = filter.getRegion();
        RegionGroup regionGroup = filter.getRegionGroup();

        String regionTitle = region == null ? null : region.getTitle();
        String regionCode = region == null ? null : region.getCode();
        String needLayout = normalizeLayout(filter.getLayout());
        Integer maxPrice = filter.getMaxPrice();
        String groupCode = regionGroup == null ? null : regionGroup.getCode();


        List<ListingDto> filteredBase = all.stream()
                .filter(x -> needLayout == null || layoutMatches(needLayout, x))
                .filter(x -> maxPrice == null || maxPrice == 0 || (x.priceCzk() > 0 && x.priceCzk() <= maxPrice))
                .filter(x -> matchesRegion(x, regionTitle, regionCode))
                .filter(x -> matchesRegionGroup(x.locality(), groupCode))
                .filter(x -> x.priceCzk() == 0 || x.priceCzk() >= 3000)
                .sorted(Comparator.comparingInt((ListingDto x) -> listingScore(x, filter)).reversed())
                .toList();

        List<ListingDto> filtered = selectUnseenFirst(filteredBase, alreadySent, 4, 20);
        logFilterDiagnosticsBySource(all, filter, regionTitle, regionCode, needLayout, maxPrice, groupCode);
        if (ListingSourceCounts.from(all).realfree() > 0) {
            log.info("RealFree selection user={} region={} group={} input={} afterFilters={} afterDiversify={}",
                    filter.getTelegramUserId(), regionTitle, groupCode, ListingSourceCounts.from(all).realfree(),
                    ListingSourceCounts.from(filteredBase).realfree(), ListingSourceCounts.from(filtered).realfree());
        }
        return new FilterResult(filtered, lastRunStats.get().withFilterCounts(
                ListingSourceCounts.from(filteredBase), ListingSourceCounts.from(filtered)));
    }

    public record FilterResult(List<ListingDto> listings, ParserRunStats stats) {
    }

    private void logFilterDiagnosticsBySource(List<ListingDto> all,
                                              UserFilter filter,
                                              String regionTitle,
                                              String regionCode,
                                              String needLayout,
                                              Integer maxPrice,
                                              String groupCode) {
        Map<String, FilterDiagnostics> diagnosticsBySource = new LinkedHashMap<>();

        for (ListingDto x : all) {
            if (x == null) {
                continue;
            }

            String source = x.source() == null || x.source().isBlank() ? "UNKNOWN" : x.source();
            FilterDiagnostics diagnostics = diagnosticsBySource.computeIfAbsent(source, ignored -> new FilterDiagnostics());

            diagnostics.total++;

            if (x.priceCzk() <= 0) {
                diagnostics.zeroPrice++;
            }
            if (x.locality() == null || x.locality().isBlank()) {
                diagnostics.blankLocality++;
            }

            if (needLayout != null && !layoutMatches(needLayout, x)) {
                diagnostics.rejectedLayout++;
                continue;
            }

            if (maxPrice != null && maxPrice > 0 && (x.priceCzk() <= 0 || x.priceCzk() > maxPrice)) {
                diagnostics.rejectedMaxPrice++;
                continue;
            }

            if (!matchesRegion(x, regionTitle, regionCode)) {
                diagnostics.rejectedRegion++;
                if (diagnostics.firstRejectedRegionSample.isBlank()) {
                    diagnostics.firstRejectedRegionSample = listingLogSample(x);
                }
                continue;
            }

            if (!matchesRegionGroup(x.locality(), groupCode)) {
                diagnostics.rejectedRegionGroup++;
                continue;
            }

            if (x.priceCzk() > 0 && x.priceCzk() < 3000) {
                diagnostics.rejectedMinPrice++;
                continue;
            }

            diagnostics.passed++;
        }

        diagnosticsBySource.forEach((source, d) -> {
            if ("RealFree".equalsIgnoreCase(OwnerSignalDetector.visibleSource(source))) {
                log.info("RealFree filters user={} region={} input={} passed={} rejectedLayout={} rejectedMaxPrice={} rejectedCity={} rejectedDistrict={} rejectedMinPrice={}",
                        filter.getTelegramUserId(), regionTitle, d.total, d.passed, d.rejectedLayout, d.rejectedMaxPrice,
                        d.rejectedRegion, d.rejectedRegionGroup, d.rejectedMinPrice);
            }
            log.debug(
                "Filter diagnostics user={} source={} region={} group={} needLayout={} maxPrice={} "
                        + "total={} passed={} rejectedLayout={} rejectedMaxPrice={} rejectedRegion={} "
                        + "rejectedRegionGroup={} rejectedMinPrice={} zeroPrice={} blankLocality={} firstRejectedRegion={}",
                filter.getTelegramUserId(),
                source,
                regionTitle,
                groupCode,
                needLayout,
                maxPrice,
                d.total,
                d.passed,
                d.rejectedLayout,
                d.rejectedMaxPrice,
                d.rejectedRegion,
                d.rejectedRegionGroup,
                d.rejectedMinPrice,
                d.zeroPrice,
                d.blankLocality,
                d.firstRejectedRegionSample
            );
        });
    }

    private static class FilterDiagnostics {
        private int total;
        private int passed;
        private int rejectedLayout;
        private int rejectedMaxPrice;
        private int rejectedRegion;
        private int rejectedRegionGroup;
        private int rejectedMinPrice;
        private int zeroPrice;
        private int blankLocality;
        private String firstRejectedRegionSample = "";
    }

    private String listingLogSample(ListingDto dto) {
        if (dto == null) {
            return "";
        }

        String sample = "title=" + firstNonBlank(dto.title(), "")
                + ", locality=" + firstNonBlank(dto.locality(), "")
                + ", layout=" + firstNonBlank(dto.layout(), "")
                + ", price=" + dto.priceCzk()
                + ", link=" + firstNonBlank(dto.link(), "");

        return sample.replace('\u00A0', ' ')
                .replaceAll("\\s+", " ")
                .trim();
    }

    private boolean matchesRegion(ListingDto dto, String regionTitle, String regionCode) {
        if (dto == null) return false;

        return CitySearchScope.matches(dto.locality(), regionTitle);
    }

    /** Warm only Bazos in fair order; user notification order remains unchanged. */
    public void refreshBazosForRegions(List<Region> regions) {
        Map<String, Region> unique = new LinkedHashMap<>();
        for (Region region : regions) {
            if (region != null && region.getCode() != null) unique.putIfAbsent(region.getCode(), region);
        }
        bazosLastAttempt.keySet().retainAll(unique.keySet());
        List<Region> ordered = new ArrayList<>(unique.values());
        ordered.sort(Comparator.comparingLong(region -> bazosLastAttempt.getOrDefault(region.getCode(), 0L)));
        for (Region region : ordered) {
            if (bazosParser.isRateLimitedForCurrentCycle()) break;
            try {
                sourceCache.get("bazos:" + region.getCode(), () -> {
                    if (bazosParser.isRateLimitedForCurrentCycle()) throw new IOException("Bazos requests paused");
                    bazosLastAttempt.put(region.getCode(), bazosAttemptSequence.incrementAndGet());
                    log.info("Bazos queued refresh region={}", regionTitle(region));
                    return bazosParser.fetchListings(region);
                });
            } catch (IOException | RuntimeException e) {
                log.debug("Bazos queued refresh deferred region={} error={}", regionTitle(region), e.getMessage());
            }
        }
    }

    public void resetBazosRateLimitCycle() {
        bazosParser.resetRateLimitCycle();
    }

    public void resetSrealityTemporaryUnavailableCycle() {
        srealityParser.resetTemporaryUnavailableCycle();
    }

    private String regionTitle(Region region) {
        return region != null ? region.getTitle() : "default";
    }

    private List<ListingDto> dedupeByLink(List<ListingDto> input) {
        Map<String, ListingDto> map = new LinkedHashMap<>();

        for (ListingDto dto : input) {
            if (dto == null || dto.link() == null || dto.link().isBlank()) continue;
            map.putIfAbsent(dto.link(), dto);
        }

        return new ArrayList<>(map.values());
    }

    List<ListingDto> dedupeBySignature(List<ListingDto> input) {
        Map<String, ListingDto> unique = new LinkedHashMap<>();
        for (ListingDto dto : input) {
            if (dto == null) continue;
            String signature = conservativeSignature(dto);
            String key = signature == null ? "LINK:" + dto.link() : "FLAT:" + signature;
            unique.merge(key, dto, this::pickBetterListing);
        }
        return new ArrayList<>(unique.values());
    }

    private String conservativeSignature(ListingDto dto) {
        if (dto.locality() == null || dto.priceCzk() <= 0) return null;
        String layout = normalizeLayout(dto.layout());
        if (layout == null) return null;
        String address = java.text.Normalizer.normalize(dto.locality(), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").replaceAll("\\p{Cf}", "")
                .toLowerCase(java.util.Locale.ROOT).replaceAll("[\\p{Z}\\s]+", " ").trim();
        // Require a street AND house number, plus a separate city/address component.
        // City-only, street-only and unknown-layout ads retain their own URLs.
        String[] parts = address.split(",");
        if (parts.length < 2) return null;
        boolean numberedStreet = false;
        for (String part : parts) {
            var house = java.util.regex.Pattern.compile("^([\\p{L} .'-]+?)\\s+(\\d+[a-z]?(?:/\\d+[a-z]?)?)$").matcher(part.trim());
            if (!house.matches()) continue;
            String name = house.group(1).trim();
            if (SrealityParser.getDistrictId(name.toUpperCase(java.util.Locale.ROOT).replace(' ', '_')) != null) continue;
            numberedStreet = true;
        }
        if (!numberedStreet) return null;
        var area = java.util.regex.Pattern.compile("(?i)(\\d+(?:[.,]\\d+)?)\\s*m(?:2|²)\\b")
                .matcher(dto.title() == null ? "" : dto.title());
        if (!area.find()) return null;
        String size = new java.math.BigDecimal(area.group(1).replace(',', '.')).stripTrailingZeros().toPlainString();
        return address + "|" + layout + "|" + size + "|" + dto.priceCzk();
    }

    private boolean matchesRegionGroup(String locality, String groupCode) {
        if (groupCode == null || groupCode.isBlank()) return true;

        if (groupCode.startsWith("BRNO_")) {
            return matchesBrnoGroup(locality, groupCode);
        }

        if ("PRAHA_ALL".equals(groupCode)) {
            return isPrahaListing(locality);
        }

        if (groupCode.startsWith("PRAHA_") && !isPrahaListing(locality)) {
            return false;
        }

        int district = extractPrahaDistrict(locality);

        if (district == -1) return false;

        return switch (groupCode) {
            case "PRAHA_1_3" -> district >= 1 && district <= 3;
            case "PRAHA_4_6" -> district >= 4 && district <= 6;
            case "PRAHA_7_10" -> district >= 7 && district <= 10;
            case "PRAHA_11_15" -> district >= 11 && district <= 15;
            case "PRAHA_16_18" -> district >= 16 && district <= 18;
            case "PRAHA_19_22" -> district >= 19 && district <= 22;
            default -> true;
        };
    }

    private boolean matchesBrnoGroup(String locality, String groupCode) {
        if (!isBrnoListing(locality)) {
            return false;
        }

        String normalized = normalizeLocality(locality);
        return switch (groupCode) {
            case "BRNO_ALL" -> true;
            case "BRNO_CENTER" -> containsAny(normalized,
                    "brno stred", "brno mesto", "stare brno", "veveri", "trnita", "zabrdovice", "styrice", "stranice", "pisarky");
            case "BRNO_NORTH" -> containsAny(normalized,
                    "zabovresky", "kralovo pole", "brno sever", "cerna pole", "medlanky", "reckovice", "mokra hora", "malomerice", "obrany");
            case "BRNO_EAST" -> containsAny(normalized,
                    "zidenice", "cernovice", "vinohrady", "lisen", "slatina", "turany", "brnenske ivanovice", "holasky", "dvorska");
            case "BRNO_SOUTH" -> containsAny(normalized,
                    "bohunice", "stary liskovec", "novy liskovec", "strellice", "chrlice", "prizrenice");
            case "BRNO_WEST" -> containsAny(normalized,
                    "bystrc", "komin", "jundrov", "kohoutovice", "bosonohy", "ivanovice", "jehnice");
            default -> false;
        };
    }

    private boolean isBrnoListing(String locality) {
        if (locality == null || locality.isBlank()) {
            return false;
        }
        String normalized = normalizeLocality(locality);
        return normalized.contains("brno") || containsAny(normalized,
                "zabovresky", "kralovo pole", "zidenice", "cernovice", "vinohrady", "lisen", "slatina",
                "bystrc", "bohunice", "stary liskovec", "novy liskovec", "komin", "jundrov", "kohoutovice");
    }

    private boolean containsAny(String value, String... parts) {
        for (String part : parts) {
            if (value.contains(part)) {
                return true;
            }
        }
        return false;
    }

    private boolean isPrahaListing(String locality) {
        if (locality == null || locality.isBlank()) return false;

        String lower = normalizeLocality(locality);

        return lower.contains("praha")
                || lower.contains("zizkov")
                || lower.contains("vinohrady")
                || lower.contains("vrsovice")
                || lower.contains("nusle")
                || lower.contains("letnany")
                || lower.contains("holesovice")
                || lower.contains("smichov")
                || lower.contains("chodov")
                || lower.contains("stodulky")
                || lower.contains("dejvice")
                || lower.contains("karlin")
                || lower.contains("liben")
                || lower.contains("kobylisy")
                || lower.contains("prosek")
                || lower.contains("vysocany")
                || lower.contains("troja")
                || lower.contains("michle")
                || lower.contains("branik")
                || lower.contains("modrany")
                || lower.contains("krc")
                || lower.contains("hlubocepy")
                || lower.contains("bubenec")
                || lower.contains("ruzyne")
                || lower.contains("stresovice")
                || lower.contains("vokovice")
                || lower.contains("suchdol")
                || lower.contains("brevnov")
                || lower.contains("bohnice")
                || lower.contains("cimice")
                || lower.contains("hrdlorezy")
                || lower.contains("strasnice")
                || lower.contains("zabehlice")
                || lower.contains("haje")
                || lower.contains("cerny most")
                || lower.contains("hostavice")
                || lower.contains("hostivar")
                || lower.contains("mecholupy")
                || lower.contains("podoli")
                || lower.contains("zlicin")
                || lower.contains("kunratice")
                || lower.contains("dablice");
    }

    private int extractPrahaDistrict(String locality) {
        if (locality == null || locality.isBlank()) return -1;

        String lower = normalizeLocality(locality);

        for (int i = 22; i >= 1; i--) {
            if (lower.matches(".*\\bpraha\\s+" + i + "\\b.*")
                    || lower.matches(".*\\bpraha-" + i + "\\b.*")
                    || lower.endsWith("praha " + i)
                    || lower.endsWith("praha-" + i)) {
                return i;
            }
        }

        if (lower.contains("stare mesto")) return 1;
        if (lower.contains("nove mesto")) return 1;
        if (lower.contains("mala strana")) return 1;
        if (lower.contains("vinohrady")) return 2;
        if (lower.contains("vysehrad")) return 2;
        if (lower.contains("zizkov")) return 3;
        if (lower.contains("jarov")) return 3;
        if (lower.contains("modrany")) return 4;
        if (lower.contains("branik")) return 4;
        if (lower.contains("krc")) return 4;
        if (lower.contains("michle")) return 4;
        if (lower.contains("nusle")) return 4;
        if (lower.contains("podoli")) return 4;
        if (lower.contains("smichov")) return 5;
        if (lower.contains("jinonice")) return 5;
        if (lower.contains("hlubocepy")) return 5;
        if (lower.contains("zlicin")) return 5;
        if (lower.contains("dejvice")) return 6;
        if (lower.contains("bubenec")) return 6;
        if (lower.contains("ruzyne")) return 6;
        if (lower.contains("stresovice")) return 6;
        if (lower.contains("vokovice")) return 6;
        if (lower.contains("suchdol")) return 6;
        if (lower.contains("brevnov")) return 6;
        if (lower.contains("holesovice")) return 7;
        if (lower.contains("troja")) return 7;
        if (lower.contains("liben")) return 8;
        if (lower.contains("karlin")) return 8;
        if (lower.contains("bohnice")) return 8;
        if (lower.contains("cimice")) return 8;
        if (lower.contains("kobylisy")) return 8;
        if (lower.contains("dablice")) return 8;
        if (lower.contains("vysocany")) return 9;
        if (lower.contains("letnany")) return 9;
        if (lower.contains("prosek")) return 9;
        if (lower.contains("hloubetin")) return 9;
        if (lower.contains("hrdlorezy")) return 9;
        if (lower.contains("vrsovice")) return 10;
        if (lower.contains("strasnice")) return 10;
        if (lower.contains("zabehlice")) return 10;
        if (lower.contains("chodov")) return 11;
        if (lower.contains("haje")) return 11;
        if (lower.contains("kamyk")) return 12;
        if (lower.contains("stodulky")) return 13;
        if (lower.contains("cerny most")) return 14;
        if (lower.contains("hostavice")) return 14;
        if (lower.contains("hostivar")) return 15;
        if (lower.contains("horni mecholupy")) return 15;
        if (lower.contains("dolni mecholupy")) return 15;
        if (lower.contains("mecholupy")) return 15;

        return -1;
    }

    private boolean layoutMatches(String needLayout, ListingDto listing) {
        String normalizedNeed = normalizeLayout(needLayout);
        String normalizedListing = normalizeLayout(listing.layout());

        if (normalizedNeed == null) return true;
        if (normalizedListing == null) return false;

        // The owner form stores the category, not an exact kitchen configuration.
        if (OwnerSignalDetector.isVerifiedOwnerListing(listing) && normalizedListing.matches("[1-4]")) {
            return normalizedNeed.equals(normalizedListing) || normalizedNeed.startsWith(normalizedListing + "+");
        }

        if ("room".equals(normalizedNeed) || "pokoj".equals(normalizedNeed)) {
            return normalizedListing.equals("room") || normalizedListing.equals("pokoj");
        }

        if ("1".equals(normalizedNeed) || "1+kk".equals(normalizedNeed) || "1+1".equals(normalizedNeed)) {
            return normalizedListing.equals("1+kk") || normalizedListing.equals("1+1");
        }

        if ("2".equals(normalizedNeed) || "2+kk".equals(normalizedNeed) || "2+1".equals(normalizedNeed)) {
            return normalizedListing.equals("2+kk") || normalizedListing.equals("2+1");
        }

        if ("3".equals(normalizedNeed) || "3+kk".equals(normalizedNeed) || "3+1".equals(normalizedNeed)) {
            return normalizedListing.equals("3+kk") || normalizedListing.equals("3+1");
        }

        if ("4".equals(normalizedNeed)
                || "4+".equals(normalizedNeed)
                || "4+kk".equals(normalizedNeed)
                || "4+1".equals(normalizedNeed)) {
            return normalizedListing.startsWith("4+")
                    || normalizedListing.startsWith("5+")
                    || normalizedListing.startsWith("6+")
                    || normalizedListing.startsWith("7+")
                    || normalizedListing.startsWith("8+");
        }

        return false;
    }

    private String normalizeLayout(String s) {
        if (s == null || s.isBlank()) return null;

        String normalized = s.toLowerCase().replaceAll("\\s+", "");

        if ("ROOM".equalsIgnoreCase(s) || "pokoj".equals(normalized)) {
            return "room";
        }

        return normalized;
    }

    private String normalizeLocality(String s) {
        if (s == null || s.isBlank()) return null;

        return s.toLowerCase()
                .replace('ě', 'e')
                .replace('š', 's')
                .replace('č', 'c')
                .replace('ř', 'r')
                .replace('ž', 'z')
                .replace('ý', 'y')
                .replace('á', 'a')
                .replace('í', 'i')
                .replace('é', 'e')
                .replace('ů', 'u')
                .replace('ú', 'u')
                .replace('ň', 'n')
                .replace('ď', 'd')
                .replace('ť', 't')
                .replace('ľ', 'l')
                .replace('ĺ', 'l')
                .replace('ó', 'o')
                .replace('?', ' ')
                .replaceAll("[^a-z0-9\\s,-]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private ListingDto pickBetterListing(ListingDto a, ListingDto b) {
        return scoreListing(b) > scoreListing(a) ? b : a;
    }

    private int scoreListing(ListingDto dto) {
        int score = 0;
        if (dto == null) return score;

        if (dto.photoUrl() != null && !dto.photoUrl().isBlank()) score += 3;
        if (dto.locality() != null && dto.locality().length() < 80) score += 2;
        if (dto.link() != null && !dto.link().isBlank()) score += 1;

        String source = dto.source() == null ? "" : dto.source().toLowerCase();

        if (source.contains("bezrealitky")) score += 5;
        else if (source.contains("digireality")) score += 5;
        else if (source.contains("sreality")) score += 4;
        else if (source.contains("idnes")) score += 3;
        else if (source.contains("bazo")) score += 2;

        return score;
    }

    private String firstNonBlank(String... values) {
        if (values == null) return null;

        for (String v : values) {
            if (v != null && !v.isBlank()) return v;
        }

        return null;
    }

    private List<ListingDto> selectUnseenFirst(List<ListingDto> ranked, Set<String> alreadySent,
                                               int maxPerSource, int totalLimit) {
        if (alreadySent.isEmpty()) return diversifyBySource(ranked, maxPerSource, totalLimit);

        List<ListingDto> unseen = new ArrayList<>();
        List<ListingDto> sent = new ArrayList<>();
        for (ListingDto listing : ranked) {
            if (listing.link() != null && alreadySent.contains(listing.link())) {
                sent.add(listing);
            } else {
                unseen.add(listing);
            }
        }

        // Complete both diversification passes for unseen listings before filling spare slots.
        List<ListingDto> result = diversifyBySource(unseen, maxPerSource, totalLimit);
        if (result.size() < totalLimit && !sent.isEmpty()) {
            result.addAll(diversifyBySource(sent, maxPerSource, totalLimit - result.size()));
        }
        return result;
    }

    private List<ListingDto> diversifyBySource(List<ListingDto> input, int maxPerSource, int totalLimit) {
        Map<String, Integer> sourceCounts = new LinkedHashMap<>();
        List<ListingDto> result = new ArrayList<>();

        for (ListingDto dto : input) {
            if (dto == null) continue;

            String source = dto.source();
            if (source == null || source.isBlank()) source = "UNKNOWN";

            int used = sourceCounts.getOrDefault(source, 0);

            if (used >= maxPerSource) continue;

            result.add(dto);
            sourceCounts.put(source, used + 1);

            if (result.size() >= totalLimit) break;
        }

        if (result.size() < totalLimit) {
            for (ListingDto dto : input) {
                if (dto == null || result.contains(dto)) continue;

                result.add(dto);

                if (result.size() >= totalLimit) break;
            }
        }

        return result;
    }

    private int listingScore(ListingDto dto, UserFilter filter) {
        if (dto == null) {
            return 0;
        }

        int score = 0;
        int price = dto.priceCzk();

        Integer maxPrice = filter == null ? null : filter.getMaxPrice();

        // Насколько цена хороша относительно бюджета пользователя
        if (price > 0) {
            if (maxPrice != null && maxPrice > 0) {
                double ratio = (double) price / maxPrice;

                if (ratio <= 0.70) score += 60;
                else if (ratio <= 0.80) score += 50;
                else if (ratio <= 0.90) score += 40;
                else if (ratio <= 1.00) score += 30;
            } else {
                if (price <= 12000) score += 60;
                else if (price <= 15000) score += 50;
                else if (price <= 18000) score += 40;
                else if (price <= 20000) score += 30;
                else if (price <= 25000) score += 20;
                else if (price <= 30000) score += 10;
            }
        } else {
            score -= 30;
        }

        if (dto.photoUrl() != null && !dto.photoUrl().isBlank()) score += 15;
        if (dto.locality() != null && !dto.locality().isBlank() && dto.locality().length() <= 80) score += 10;
        if (dto.layout() != null && !dto.layout().isBlank()) score += 10;

        String source = dto.source() == null ? "" : dto.source().toLowerCase();

        if (source.contains("bezrealitky")) score += 25;
        else if (source.contains("digireality")) score += 24;
        else if (source.contains("власник") || source.contains("owner")) score += 24;
        else if (source.contains("sreality")) score += 20;
        else if (source.contains("idnes")) score += 15;
        else if (source.contains("bazo")) score += 8;

        // Бонус, если объявление точно попало в выбранную группу Праги
        RegionGroup group = filter == null ? null : filter.getRegionGroup();
        String groupCode = group == null ? null : group.getCode();

        if (groupCode != null && !groupCode.isBlank() && matchesRegionGroup(dto.locality(), groupCode)) {
            score += 20;
        }

        return score;
    }

    public ParserRunStats getLastRunStats() {
        return lastRunStats.get();
    }

}
