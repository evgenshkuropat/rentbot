package com.yourapp.rentbot.service;

import com.yourapp.rentbot.domain.Region;
import com.yourapp.rentbot.domain.PremiumSearch;
import com.yourapp.rentbot.domain.UserFilter;
import com.yourapp.rentbot.repo.UserFilterRepo;
import com.yourapp.rentbot.service.dto.ListingDto;
import com.yourapp.rentbot.service.dto.ListingSourceCounts;
import com.yourapp.rentbot.service.dto.SchedulerRunStats;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.IdentityHashMap;
import static java.util.concurrent.TimeUnit.NANOSECONDS;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.time.Instant;

@Service
public class SchedulerService {

    private static final Logger log = LoggerFactory.getLogger(SchedulerService.class);

    private static final int MAX_PENDING_CONFIRMATIONS = 16;
    private static final int MAX_UNCERTAIN_DELIVERIES = 3;

    private final AtomicBoolean running = new AtomicBoolean(false);
    record CycleSnapshot(Instant completedAt, SchedulerRunStats stats, ListingSourceCounts regional,
                         Map<NotificationService.DeliveryOutcome, Integer> outcomes) {}
    record Incident(Instant at, String reason) {}

    private volatile CycleSnapshot completed = new CycleSnapshot(null,
            new SchedulerRunStats(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, ListingSourceCounts.empty(),
                    ListingSourceCounts.empty(), SchedulerRunStats.Timing.EMPTY), ListingSourceCounts.empty(), Map.of());
    private volatile Incident lastIncident;

    CycleSnapshot completedCycle() { return completed; }
    Incident lastIncident() { return lastIncident; }

    public Map<NotificationService.DeliveryOutcome, Integer> getLastDeliveryOutcomes() {
        return completed.outcomes();
    }

    public Instant getLastFailureAt() {
        Incident incident = lastIncident;
        Instant success = completed.completedAt();
        return incident != null && (success == null || success.isBefore(incident.at())) ? incident.at() : null;
    }

    private final AtomicReference<Instant> startedAt = new AtomicReference<>();

    private final UserFilterRepo userFilterRepo;
    private final ParserService parserService;
    private final NotificationService notificationService;
    private final PremiumService premiumService;
    private final PremiumOfferService premiumOfferService;
    private final int maxNotificationsPerUserPerCycle;
    private final int maxPremiumNotificationsPerUserPerCycle;

    public SchedulerService(UserFilterRepo userFilterRepo,
                            ParserService parserService,
                            NotificationService notificationService,
                            PremiumService premiumService,
                            PremiumOfferService premiumOfferService,
                            @Value("${rentbot.notifications.max-per-user-per-cycle:5}") int maxNotificationsPerUserPerCycle,
                            @Value("${rentbot.premium.max-notifications-per-user-per-cycle:10}") int maxPremiumNotificationsPerUserPerCycle) {
        this.userFilterRepo = userFilterRepo;
        this.parserService = parserService;
        this.notificationService = notificationService;
        this.premiumService = premiumService;
        this.premiumOfferService = premiumOfferService;
        this.maxNotificationsPerUserPerCycle = Math.max(1, maxNotificationsPerUserPerCycle);
        this.maxPremiumNotificationsPerUserPerCycle = Math.max(this.maxNotificationsPerUserPerCycle,
                maxPremiumNotificationsPerUserPerCycle);
    }

    @Scheduled(
            fixedDelayString = "${rentbot.polling.delay-ms:180000}",
            initialDelayString = "${rentbot.polling.initial-delay-ms:60000}"
    )
    public void tick() {
        if (!running.compareAndSet(false, true)) {
            log.warn("Scheduler already running, skipping...");
            return;
        }

        startedAt.set(Instant.now());
        try {
            runScheduler();
        } catch (RuntimeException failure) {
            String reason = failure instanceof CycleAborted ? failure.getMessage()
                    : DatabaseOutage.connectionFailure(failure) != null ? "Немає з’єднання з базою даних"
                    : failure.getClass().getSimpleName();
            lastIncident = new Incident(Instant.now(), reason);
            log.error("Scheduler cycle aborted; next scheduled cycle will retry", failure);
            throw failure;
        } finally {
            startedAt.set(null);
            running.set(false);
        }
    }

    // A connection outage affects every user. Avoid falling back to thousands of individual reads.
    private static void propagateCycleFailure(Exception error) {
        if (error instanceof CycleAborted failure) throw failure;
        checkInterrupted();
        DatabaseOutage.propagate(error);
    }

    private static final class CycleAborted extends IllegalStateException {
        CycleAborted(String reason) { super(reason); }
    }

    private static void checkInterrupted() {
        if (Thread.currentThread().isInterrupted()) throw new CycleAborted("Scheduler interrupted");
    }

    private void runScheduler() {
        long cycleStart = System.nanoTime();
        checkInterrupted();
        notificationService.releaseExpiredReservations();
        if (notificationService.pendingConfirmations() >= MAX_PENDING_CONFIRMATIONS) {
            throw new CycleAborted("Delivery confirmation backlog persists after retry");
        }
        parserService.resetBazosRateLimitCycle();
        parserService.resetSrealityTemporaryUnavailableCycle();

        Map<Long, UserFilter> usersById = new LinkedHashMap<>();
        for (UserFilter user : userFilterRepo.findAllActiveFull()) {
            usersById.put(user.getTelegramUserId(), user);
        }
        var extraSearches = premiumService.activeSearchesForWarmup();
        if (!extraSearches.isEmpty()) {
            for (UserFilter user : userFilterRepo.findPremiumOnlyFull(Instant.now())) {
                usersById.putIfAbsent(user.getTelegramUserId(), user);
            }
        }
        List<UserFilter> users = new ArrayList<>(usersById.values());

        if (users.isEmpty()) {
            log.info("Scheduler: no active users");
            updateLastRunStats(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, ListingSourceCounts.empty(), ListingSourceCounts.empty(),
                    new SchedulerRunStats.Timing(NANOSECONDS.toMillis(System.nanoTime() - cycleStart), 0, 0, -1, -1, -1), ListingSourceCounts.empty(), Map.of());
            return;
        }

        users.sort(Comparator.comparing(premiumService::isActive).reversed());
        log.info("Scheduler: checking {} users; premium users are processed first", users.size());

        List<Region> bazosRegions = new ArrayList<>();
        Map<Long, Region> extraRegions = new HashMap<>();
        for (PremiumSearch search : extraSearches) {
            extraRegions.put(search.getTelegramUserId(), search.getRegion());
        }
        for (UserFilter user : users) {
            if (user.isActive()) bazosRegions.add(user.getRegion());
            Region extra = extraRegions.get(user.getTelegramUserId());
            if (extra != null && premiumService.isActive(user)) bazosRegions.add(extra);
        }
        var history = new CycleHistory(users);
        long warmupStart = System.nanoTime();
        parserService.refreshBazosForRegions(bazosRegions);
        long warmupMs = NANOSECONDS.toMillis(System.nanoTime() - warmupStart);
        long regionNanos = 0, firstSentMs = -1, totalDelayNanos = 0, maxDelayNanos = 0;
        int timedSends = 0;
        Map<ListingDto, Long> readyAt = new IdentityHashMap<>();

        Map<String, List<ListingDto>> listingsCache = new HashMap<>();

        int usersProcessed = 0;
        int usersWithMatches = 0;
        int totalCandidates = 0;
        var deliveryOutcomes = new java.util.EnumMap<NotificationService.DeliveryOutcome, Integer>(NotificationService.DeliveryOutcome.class);
        int totalSendAttempts = 0;
        int historyChecksSaved = 0;
        int totalSent = 0;
        int totalSkippedByLimit = 0;
        int parserRuns = 0;
        int unattemptedInactive = 0, unattemptedLimitAlreadySent = 0, unattemptedProcessingError = 0;
        ListingSourceCounts aggregateBase = ListingSourceCounts.empty();
        ListingSourceCounts aggregateFinal = ListingSourceCounts.empty();
        int ownerMatches = 0;
        int usersWithOwnerMatches = 0;

        int consecutiveUncertain = 0;
        for (UserFilter user : users) {
            checkInterrupted();
            Long userId = user.getTelegramUserId();
            int userCandidateCount = 0, userHandledCount = 0;

            try {
                usersProcessed++;
                boolean premiumUser = premiumService.isActive(user);

                List<ListingDto> listings = new ArrayList<>();
                Set<String> sentLinks = new HashSet<>();
                if (user.isActive()) {
                    String cacheKey = cacheKey(user);
                    List<ListingDto> allListings = listingsCache.get(cacheKey);

                    if (allListings == null) {
                        long fetchStart = System.nanoTime();
                        allListings = parserService.fetchListingsForFilter(user);
                        long ready = System.nanoTime();
                        regionNanos += ready - fetchStart;
                        for (ListingDto row : allListings) readyAt.putIfAbsent(row, ready);
                        listingsCache.put(cacheKey, allListings);
                        parserRuns++;
                        log.info("Scheduler: parsed key={} listings={}", cacheKey, allListings.size());
                    }

                    sentLinks.addAll(history.forUser(userId, allListings));
                    ParserService.FilterResult filterResult = parserService.filterForScheduler(allListings, user, sentLinks);
                    listings.addAll(filterResult.listings());
                    aggregateBase = aggregateBase.plus(filterResult.stats().filteredBaseSources());
                } else if (premiumUser) {
                    log.info("Scheduler: premium-only user={} main search inactive", userId);
                }

                // Keep main-search eligibility when the two searches overlap.
                Set<String> mainLinks = new HashSet<>();
                if (premiumUser) for (ListingDto row : listings) mainLinks.add(row.link());
                List<ListingDto> premiumMatches = List.of();
                if (premiumUser) {
                    // The second search may have been stopped during warmup.
                    PremiumSearch extraSearch = premiumService.findActiveSearch(userId).orElse(null);
                    if (extraSearch != null) {
                        try {
                            UserFilter premiumFilter = premiumService.asFilter(user, extraSearch);
                            String premiumCacheKey = cacheKey(premiumFilter);
                            List<ListingDto> premiumListings = listingsCache.get(premiumCacheKey);
                            if (premiumListings == null) {
                                long fetchStart = System.nanoTime();
                                premiumListings = parserService.fetchListingsForFilter(premiumFilter);
                                long ready = System.nanoTime();
                                regionNanos += ready - fetchStart;
                                for (ListingDto row : premiumListings) readyAt.putIfAbsent(row, ready);
                                listingsCache.put(premiumCacheKey, premiumListings);
                                parserRuns++;
                                log.info("Scheduler: parsed premium key={} listings={}", premiumCacheKey, premiumListings.size());
                            }
                            if (!user.isActive() || !premiumCacheKey.equals(cacheKey(user))) {
                                sentLinks.addAll(notificationService.alreadySentLinks(userId, premiumListings));
                            }
                            ParserService.FilterResult premiumFilterResult = parserService.filterForScheduler(premiumListings, premiumFilter, sentLinks);
                            premiumUser = premiumService.isActive(user);
                            if (premiumUser) premiumMatches = premiumFilterResult.listings();
                            aggregateBase = aggregateBase.plus(premiumFilterResult.stats().filteredBaseSources());
                            listings = interleaveUnique(premiumMatches, listings);
                            log.info("Scheduler: premium search user={} candidates={}", userId, premiumMatches.size());
                        } catch (Exception e) {
                            propagateCycleFailure(e);
                            log.error("Error processing premium search for user {}", userId, e);
                        }
                    }
                }

                if (listings == null || listings.isEmpty()) {
                    log.debug("User {}: no matching listings", userId);
                    continue;
                }

                if (premiumUser) {
                    listings = prioritizeOwnerListings(listings, sentLinks);
                }

                usersWithMatches++;
                totalCandidates += listings.size();
                userCandidateCount = listings.size();
                ListingSourceCounts userSources = ListingSourceCounts.from(listings);
                aggregateFinal = aggregateFinal.plus(userSources);
                int ownerMatchesForUser = userSources.verifiedOwner();
                ownerMatches += ownerMatchesForUser;
                if (ownerMatchesForUser > 0) {
                    usersWithOwnerMatches++;
                }

                int sentForUser = 0;
                int premiumSentForUser = 0;
                boolean hasNewListingsBeyondFreeLimit = false;
                Set<String> premiumLinks = premiumMatches.stream()
                        .map(ListingDto::link)
                        .filter(link -> link != null && !link.isBlank())
                        .collect(java.util.stream.Collectors.toSet());
                int notificationLimit = premiumUser
                        ? maxPremiumNotificationsPerUserPerCycle
                        : maxNotificationsPerUserPerCycle;

                for (ListingDto listing : listings) {
                    checkInterrupted();
                    if (premiumUser && !premiumService.isActive(user)) {
                        premiumUser = false;
                        notificationLimit = maxNotificationsPerUserPerCycle;
                    }
                    if (!premiumUser && !premiumMatches.isEmpty() && !mainLinks.contains(listing.link())) {
                        unattemptedInactive++;
                        userHandledCount++;
                        continue;
                    }
                    if (!user.isActive() && !premiumUser) {
                        int remaining = userCandidateCount - userHandledCount;
                        unattemptedInactive += remaining;
                        log.info("Scheduler candidates not attempted user={} reason=user_inactive count={}", userId, remaining);
                        userHandledCount = userCandidateCount;
                        break;
                    }

                    // Only positive batch hits are final. Recheck misses against live history.
                    boolean knownSent = sentLinks.contains(listing.link());
                    if (knownSent) historyChecksSaved++;
                    if (sentForUser >= notificationLimit) {
                        if (!knownSent && !notificationService.wasAlreadySent(userId, listing)) {
                            totalSkippedByLimit++;
                            hasNewListingsBeyondFreeLimit = true;
                        } else {
                            unattemptedLimitAlreadySent++;
                        }
                        userHandledCount++;
                        continue;
                    }

                    try {
                        totalSendAttempts++;
                        userHandledCount++;
                        var outcome = knownSent ? NotificationService.DeliveryOutcome.ALREADY_SENT
                                : notificationService.sendWithOutcome(user, listing, premiumUser);
                        if (outcome == null) outcome = NotificationService.DeliveryOutcome.FAILED;
                        deliveryOutcomes.merge(outcome, 1, Integer::sum);
                        // Local skips do not tell us whether Telegram has recovered.
                        if (outcome == NotificationService.DeliveryOutcome.UNCERTAIN) {
                            if (++consecutiveUncertain >= MAX_UNCERTAIN_DELIVERIES) {
                                throw new CycleAborted("Consecutive uncertain Telegram deliveries: " + consecutiveUncertain);
                            }
                        } else if (outcome == NotificationService.DeliveryOutcome.SENT
                                || outcome == NotificationService.DeliveryOutcome.SENT_UNRECORDED
                                || outcome == NotificationService.DeliveryOutcome.BLOCKED) {
                            consecutiveUncertain = 0;
                        }
                        if (outcome == NotificationService.DeliveryOutcome.SENT_UNRECORDED
                                && notificationService.pendingConfirmations() >= MAX_PENDING_CONFIRMATIONS) {
                            throw new CycleAborted("Too many unconfirmed delivery writes");
                        }
                        checkInterrupted();
                        if (outcome == NotificationService.DeliveryOutcome.BLOCKED) {
                            unattemptedInactive += userCandidateCount - userHandledCount;
                            userHandledCount = userCandidateCount;
                            break;
                        }
                        if (outcome == NotificationService.DeliveryOutcome.SENT
                                || outcome == NotificationService.DeliveryOutcome.SENT_UNRECORDED) {
                            long sentAt = System.nanoTime();
                            if (firstSentMs < 0) firstSentMs = NANOSECONDS.toMillis(sentAt - cycleStart);
                            Long ready = readyAt.get(listing);
                            if (ready != null) {
                                long elapsed = sentAt - ready;
                                totalDelayNanos += elapsed;
                                maxDelayNanos = Math.max(maxDelayNanos, elapsed);
                                timedSends++;
                            }
                            sentForUser++;
                            totalSent++;
                            if (premiumLinks.contains(listing.link())) {
                                premiumSentForUser++;
                            }
                        }
                    } catch (Exception e) {
                        propagateCycleFailure(e);
                        deliveryOutcomes.merge(NotificationService.DeliveryOutcome.FAILED, 1, Integer::sum);
                        log.error("Error sending listing to user {} link={}", userId, listing.link(), e);
                    }
                }

                if (premiumUser && !premiumMatches.isEmpty()) {
                    log.info("Scheduler: premium search user={} candidates={} sent={}", userId, premiumMatches.size(), premiumSentForUser);
                }

                if (!premiumUser && hasNewListingsBeyondFreeLimit) {
                    premiumOfferService.showIfEligible(user, PremiumOfferService.Trigger.FREE_NOTIFICATION_LIMIT);
                }

            } catch (Exception e) {
                propagateCycleFailure(e);
                int remaining = userCandidateCount - userHandledCount;
                unattemptedProcessingError += remaining;
                log.error("Error processing user {} unattemptedCandidates={}", userId, remaining, e);
            }
        }

        checkInterrupted();
        log.info(
                "Scheduler finished: usersProcessed={}, usersWithMatches={}, parserRuns={}, totalCandidates={}, totalSendAttempts={}, totalSent={}, totalSkippedByLimit={}, freeNotificationLimit={}, premiumNotificationLimit={}, aggregateFilteredBase={}, aggregateFinal={}",
                usersProcessed,
                usersWithMatches,
                parserRuns,
                totalCandidates,
                totalSendAttempts,
                totalSent,
                totalSkippedByLimit,
                maxNotificationsPerUserPerCycle,
                maxPremiumNotificationsPerUserPerCycle,
                aggregateBase.total(),
                aggregateFinal.total()
        );

        log.info("Scheduler delivery outcomes attempted={} outcomes={} unaccounted={} historyChecksSaved={}",
                totalSendAttempts, deliveryOutcomes,
                totalSendAttempts - deliveryOutcomes.values().stream().mapToInt(Integer::intValue).sum(), historyChecksSaved);

        log.info("Scheduler candidate accounting candidates={} attempted={} unattemptedInactive={} unattemptedLimitNew={} unattemptedLimitAlreadySent={} unattemptedProcessingError={} unaccounted={}",
                totalCandidates, totalSendAttempts, unattemptedInactive, totalSkippedByLimit,
                unattemptedLimitAlreadySent, unattemptedProcessingError,
                totalCandidates - totalSendAttempts - unattemptedInactive - totalSkippedByLimit
                        - unattemptedLimitAlreadySent - unattemptedProcessingError);

        var timing = new SchedulerRunStats.Timing(NANOSECONDS.toMillis(System.nanoTime() - cycleStart),
                warmupMs, NANOSECONDS.toMillis(regionNanos), firstSentMs,
                timedSends == 0 ? -1 : NANOSECONDS.toMillis(totalDelayNanos / timedSends),
                timedSends == 0 ? -1 : NANOSECONDS.toMillis(maxDelayNanos));
        log.info("Scheduler main history users={} reads={} batchFailures={} durationMs={}",
                history.usersChecked, history.reads, history.failures, NANOSECONDS.toMillis(history.elapsed));
        log.info("Scheduler timing cycleMs={} bazosWarmupMs={} regionsMs={} firstSentMs={} averageReadyToSentMs={} maxReadyToSentMs={} timedSends={}",
                timing.cycleMs(), warmupMs, timing.regionsMs(), firstSentMs, timing.averageReadyToSentMs(),
                timing.maxReadyToSentMs(), timedSends);
        updateLastRunStats(
                usersProcessed,
                usersWithMatches,
                parserRuns,
                totalCandidates,
                totalSendAttempts,
                totalSent,
                totalSkippedByLimit,
                aggregateBase.total(),
                aggregateFinal.total(),
                ownerMatches,
                usersWithOwnerMatches,
                aggregateBase,
                aggregateFinal, timing,
                listingsCache.values().stream().map(ListingSourceCounts::from)
                        .reduce(ListingSourceCounts.empty(), ListingSourceCounts::plus),
                Map.copyOf(deliveryOutcomes)
        );
    }

    public SchedulerRunStats getLastRunStats() {
        return completed.stats();
    }

    public Instant getLastCompletedAt() {
        return completed.completedAt();
    }

    public boolean isRunning() { return running.get(); }

    public Instant getStartedAt() { return startedAt.get(); }

    private void updateLastRunStats(int usersProcessed,
                                    int usersWithMatches,
                                    int parserRuns,
                                    int totalCandidates,
                                    int totalSendAttempts,
                                    int totalSent,
                                    int totalSkippedByLimit,
                                    int aggregateFilteredBase,
                                    int aggregateFinal,
                                    int ownerMatches,
                                    int usersWithOwnerMatches,
                                    ListingSourceCounts baseSources,
                                    ListingSourceCounts finalSources, SchedulerRunStats.Timing timing,
                                    ListingSourceCounts regional, Map<NotificationService.DeliveryOutcome, Integer> outcomes) {
        completed = new CycleSnapshot(Instant.now(), new SchedulerRunStats(
                usersProcessed,
                usersWithMatches,
                parserRuns,
                totalCandidates,
                totalSendAttempts,
                totalSent,
                totalSkippedByLimit,
                aggregateFilteredBase,
                aggregateFinal,
                ownerMatches,
                usersWithOwnerMatches,
                baseSources,
                finalSources, timing
        ), regional, outcomes);
    }

    // Plan reads by region without changing Premium priority or the delivery order.
    private final class CycleHistory {
        private static final int BATCH_SIZE = 32;
        private final Map<Long, List<Long>> batches = new HashMap<>();
        private final Map<Long, Set<String>> pending = new HashMap<>();
        private int usersChecked, reads, failures;
        private long elapsed;

        CycleHistory(List<UserFilter> users) {
            Map<String, List<Long>> byRegion = new HashMap<>();
            for (UserFilter user : users) {
                if (user.isActive()) {
                    byRegion.computeIfAbsent(cacheKey(user), key -> new ArrayList<>()).add(user.getTelegramUserId());
                }
            }
            for (var ids : byRegion.values()) {
                for (int i = 0; i < ids.size(); i += BATCH_SIZE) {
                    var batch = ids.subList(i, Math.min(i + BATCH_SIZE, ids.size()));
                    if (batch.size() > 1) batches.put(ids.get(i), batch);
                }
            }
        }

        Set<String> forUser(Long id, List<ListingDto> rows) {
            usersChecked++;
            var cached = pending.remove(id);
            if (cached != null) return cached;
            if (rows.isEmpty()) return Set.of();
            long start = System.nanoTime();
            try {
                var batch = batches.remove(id);
                if (batch != null) {
                    reads++;
                    try {
                        var matches = notificationService.historyForUsers(batch, rows);
                        for (Long recipient : batch) {
                            pending.put(recipient, matches.getOrDefault(recipient, Set.of()));
                        }
                        return pending.remove(id);
                    } catch (RuntimeException e) {
                        propagateCycleFailure(e);
                        failures++;
                        log.warn("Scheduler history batch failed, falling back to individual checks", e);
                    }
                }
                reads++;
                return notificationService.alreadySentLinks(id, rows);
            } finally {
                elapsed += System.nanoTime() - start;
            }
        }
    }

    private String cacheKey(UserFilter user) {
        Region region = user.getRegion();

        if (region == null || region.getCode() == null) {
            return "DEFAULT";
        }

        return region.getCode();
    }

    private List<ListingDto> interleaveUnique(List<ListingDto> first, List<ListingDto> second) {
        List<ListingDto> result = new ArrayList<>();
        Set<String> links = new HashSet<>();
        int firstIndex = 0;
        int secondIndex = 0;

        while (firstIndex < first.size() || secondIndex < second.size()) {
            if (firstIndex < first.size()) addIfNew(result, links, first.get(firstIndex++));
            if (secondIndex < second.size()) addIfNew(result, links, second.get(secondIndex++));
        }
        return result;
    }

    private void addIfNew(List<ListingDto> target, Set<String> links, ListingDto listing) {
        if (listing == null || listing.link() == null || listing.link().isBlank() || !links.add(listing.link())) {
            return;
        }
        target.add(listing);
    }

    private List<ListingDto> prioritizeOwnerListings(List<ListingDto> listings, Set<String> sentLinks) {
        return listings.stream()
                .sorted(Comparator.comparing((ListingDto listing) -> sentLinks.contains(listing.link()))
                        .thenComparing(Comparator.comparingInt(this::ownerPriority).reversed()))
                .toList();
    }

    private int ownerPriority(ListingDto listing) {
        if (OwnerSignalDetector.isVerifiedOwnerListing(listing)) {
            return 2;
        }
        return OwnerSignalDetector.isPossibleOwnerListing(listing) ? 1 : 0;
    }
}
