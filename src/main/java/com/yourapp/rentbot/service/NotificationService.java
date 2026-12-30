package com.yourapp.rentbot.service;

import com.yourapp.rentbot.domain.SentLog;
import com.yourapp.rentbot.domain.UserFilter;
import com.yourapp.rentbot.i18n.Language;
import com.yourapp.rentbot.repo.SentLogRepo;
import com.yourapp.rentbot.repo.UserFilterRepo;
import com.yourapp.rentbot.service.dto.ListingDto;
import com.yourapp.rentbot.ui.Keyboards;
import com.yourapp.rentbot.ui.ListingCard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.send.SendPhoto;
import org.telegram.telegrambots.meta.api.objects.InputFile;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.meta.generics.TelegramClient;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final TelegramClient telegramClient;
    private final TelegramBackoff backoff;
    // Only Telegram-accepted deliveries. Unknown outcomes keep the normal reservation timeout.
    private record Confirmation(long id, Instant deliveredAt) {}
    private final java.util.concurrent.ArrayBlockingQueue<Confirmation> confirmations =
            new java.util.concurrent.ArrayBlockingQueue<>(1024);

    public int pendingConfirmations() { return confirmations.size(); }
    private final SentLogRepo sentLogRepo;
    private final UserFilterRepo userFilterRepo;
    private final ListingCacheService listingCacheService;
    private final RealFreeParser realFreeParser;

    private static final long FAILED_PHOTO_TTL_MS = 30 * 60 * 1000L;
    private final java.util.concurrent.ConcurrentHashMap<String, Long> failedPhotoUrls = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.function.LongSupplier clock;
    @org.springframework.beans.factory.annotation.Value("${rentbot.sent-log.repost-days:7}")
    private int repostDays = 7;

    // Regional rows are shared across users. Cache only the derived identity, never user history.
    private final Map<ListingDto, Optional<String>> identities = Collections.synchronizedMap(new WeakHashMap<>());

    private String fingerprint(ListingDto listing) {
        if (repostDays <= 0) return null;
        return identities.computeIfAbsent(listing, row -> Optional.ofNullable(ListingIdentity.fingerprint(row)))
                .orElse(null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public NotificationService(TelegramClient telegramClient,
                               SentLogRepo sentLogRepo,
                               UserFilterRepo userFilterRepo,
                               ListingCacheService listingCacheService,
                               RealFreeParser realFreeParser) {
        this(telegramClient, sentLogRepo, userFilterRepo, listingCacheService, realFreeParser, System::currentTimeMillis);
    }

    NotificationService(TelegramClient telegramClient, SentLogRepo sentLogRepo, UserFilterRepo userFilterRepo,
                        ListingCacheService listingCacheService, RealFreeParser realFreeParser,
                        java.util.function.LongSupplier clock) {
        this.clock = clock;
        this.backoff = new TelegramBackoff(clock);
        this.telegramClient = telegramClient;
        this.sentLogRepo = sentLogRepo;
        this.userFilterRepo = userFilterRepo;
        this.listingCacheService = listingCacheService;
        this.realFreeParser = realFreeParser;
    }

    public boolean sendIfNotSent(UserFilter user, ListingDto listing) {
        return sendIfNotSent(user, listing, false);
    }

    public enum DeliveryOutcome { SENT, ALREADY_SENT, UNAVAILABLE, INACTIVE_USER, INVALID_LINK, BLOCKED, RATE_LIMITED, UNCERTAIN, SENT_UNRECORDED, FAILED }

    public boolean sendIfNotSent(UserFilter user, ListingDto listing, boolean premiumUser) {
        return sendWithOutcome(user, listing, premiumUser) == DeliveryOutcome.SENT;
    }

    public DeliveryOutcome sendWithOutcome(UserFilter user, ListingDto listing, boolean premiumUser) {
        if (!user.isActive() && !premiumUser) {
            return DeliveryOutcome.INACTIVE_USER;
        }

        Long chatId = user.getTelegramUserId();
        String key = listing.link();

        if (key == null || key.isBlank()) {
            return DeliveryOutcome.INVALID_LINK;
        }

        if (backoff.paused()) return DeliveryOutcome.RATE_LIMITED;
        if (wasAlreadySent(chatId, listing)) {
            return DeliveryOutcome.ALREADY_SENT;
        }

        if (!isAvailableForDelivery(listing)) return DeliveryOutcome.UNAVAILABLE;
        // A cycle can run for minutes. Recheck only new deliverable candidates before reserving.
        if (!userFilterRepo.existsByTelegramUserIdAndActiveAndUpdatedAt(chatId, user.isActive(), user.getUpdatedAt())) {
            return DeliveryOutcome.INACTIVE_USER;
        }

        Language lang = user.getLanguage() != null ? user.getLanguage() : Language.UA;

        ListingCard card = ListingCard.format(listing.title(), listing.priceCzk(), listing.locality(),
                displaySource(listing.source(), lang), formatAddedAt(listing.foundAt(), lang),
                ownerBadge(listing, premiumUser, lang), "", lang, listing.ownerContact());

        String token = listingCacheService.put(listing);
        String link = listing.link();

        SentLog reservation = new SentLog();
        reservation.setTelegramUserId(chatId);
        reservation.setListingKey(key);
        reservation.setFlatFingerprint(fingerprint(listing));
        Instant started = Instant.ofEpochMilli(clock.getAsLong());
        reservation.setSentAt(started);
        reservation.setPendingUntil(started.plus(30, ChronoUnit.MINUTES));
        try {
            // Commit the unique user/link reservation before contacting Telegram.
            sentLogRepo.saveAndFlush(reservation);
        } catch (org.springframework.dao.DataIntegrityViolationException conflict) {
            if (sentLogRepo.existsByTelegramUserIdAndListingKey(chatId, key)) return DeliveryOutcome.ALREADY_SENT;
            throw conflict;
        }
        try {
            boolean photoSent = false;
            if (hasUsablePhotoUrl(listing.photoUrl()) && !isFailedPhotoCached(listing.photoUrl())) {
                try {
                    telegramClient.execute(
                            SendPhoto.builder()
                                    .chatId(chatId)
                                    .photo(new InputFile(listing.photoUrl()))
                                    .caption(card.text())
                                    .captionEntities(card.entities())
                                    .replyMarkup(Keyboards.listingKeyboard(token, link, lang))
                                    .build()
                    );

                    photoSent = true;

                } catch (TelegramApiException e) {
                    // Only a definite photo rejection makes an immediate text fallback safe.
                    if (!isPhotoDownloadFailure(e.getMessage()) || TelegramBackoff.isLimited(e)) throw e;
                    rememberFailedPhoto(listing.photoUrl());
                    log.warn("Listing photo unavailable, cached for 30 minutes; falling back to text");
                }
            }

            if (!photoSent) {
                sendTextFallback(chatId, card, token, link, lang);
            }
        } catch (TelegramApiException e) {
            if (backoff.observe(e)) {
                sentLogRepo.delete(reservation);
                return DeliveryOutcome.RATE_LIMITED;
            }
            if (isBlockedByUser(e.getMessage())) {
                sentLogRepo.delete(reservation);
                deactivateUser(user, chatId);
                return DeliveryOutcome.BLOCKED;
            }
            if (e instanceof org.telegram.telegrambots.meta.exceptions.TelegramApiRequestException api
                    && api.getErrorCode() != null && api.getErrorCode() >= 400 && api.getErrorCode() < 500) {
                sentLogRepo.delete(reservation);
                log.warn("Telegram rejected listing code={}", api.getErrorCode());
                return DeliveryOutcome.FAILED;
            }
            log.warn("Telegram delivery uncertain; keeping reservation errorType={}", e.getClass().getSimpleName());
            return DeliveryOutcome.UNCERTAIN;
        } catch (RuntimeException e) {
            log.warn("Unexpected Telegram delivery error; keeping reservation errorType={}", e.getClass().getSimpleName());
            return DeliveryOutcome.UNCERTAIN;
        }

        Instant deliveredAt = Instant.ofEpochMilli(clock.getAsLong());
        try {
            if (sentLogRepo.confirmDelivery(reservation.getId(), deliveredAt) != 1) {
                log.error("Telegram accepted listing but reservation is no longer pending id={}", reservation.getId());
                return DeliveryOutcome.SENT_UNRECORDED;
            }
            return DeliveryOutcome.SENT;
        } catch (RuntimeException e) {
            boolean queued = reservation.getId() != null
                    && confirmations.offer(new Confirmation(reservation.getId(), deliveredAt));
            log.error("Telegram accepted listing but history confirmation failed reservationId={} queued={}",
                    reservation.getId(), queued, e);
            return DeliveryOutcome.SENT_UNRECORDED;
        }
    }

    synchronized void releaseExpiredReservations() {
        retryConfirmations();
        Instant now = Instant.ofEpochMilli(clock.getAsLong());
        int released = confirmations.isEmpty() ? sentLogRepo.releaseExpired(now)
                : sentLogRepo.releaseExpiredExcept(now, confirmations.stream().map(Confirmation::id).toList());
        if (released > 0) log.warn("Telegram expired reservations released count={}", released);
    }

    @jakarta.annotation.PreDestroy
    synchronized void flushBeforeShutdown() {
        if (confirmations.isEmpty()) return;
        try {
            retryConfirmations();
        } catch (RuntimeException unavailable) {
            log.warn("Cannot confirm deliveries during shutdown", unavailable);
        }
        if (!confirmations.isEmpty()) log.error("Shutdown with unconfirmed deliveries count={}", confirmations.size());
    }

    private void retryConfirmations() {
        // Retry the DB update, never the Telegram call.
        int restored = 0;
        int failures = 0;
        for (Confirmation item : List.copyOf(confirmations)) {
            try {
                if (sentLogRepo.confirmDelivery(item.id(), item.deliveredAt()) == 1) restored++;
                else log.warn("Reservation already confirmed or missing id={}", item.id());
                confirmations.remove(item);
            } catch (RuntimeException e) {
                DatabaseOutage.propagate(e);
                log.warn("Confirmation retry failed id={} errorType={}", item.id(), e.getClass().getSimpleName());
                if (++failures >= 16) break;
            }
        }
        if (restored > 0) log.info("Telegram confirmations restored count={}", restored);
    }

    public boolean isAvailableForDelivery(ListingDto listing) {
        if (!RealFreeParser.isRealFree(listing)) return true;
        return realFreeParser.availabilityFor(listing) == RealFreeParser.Availability.ACTIVE;
    }

    public Set<String> alreadySentLinks(Long userId, List<ListingDto> listings) {
        return historyForUsers(List.of(userId), listings).getOrDefault(userId, Set.of());
    }

    Map<Long, Set<String>> historyForUsers(List<Long> userIds, List<ListingDto> listings) {
        if (userIds.isEmpty()) return Map.of();
        // Keep one regional URL instance in pending histories instead of one JDBC string per user.
        Map<String, String> regionalLinks = new HashMap<>();
        Map<String, Set<String>> linksByFlat = new HashMap<>();
        for (ListingDto row : listings) {
            if (row.link() == null || row.link().isBlank()) continue;
            regionalLinks.putIfAbsent(row.link(), row.link());
            String flat = fingerprint(row);
            if (flat != null) linksByFlat.computeIfAbsent(flat, ignored -> new HashSet<>()).add(row.link());
        }
        Set<String> links = regionalLinks.keySet();
        if (links.isEmpty()) return Map.of();

        Instant since = Instant.ofEpochMilli(clock.getAsLong()).minus(repostDays, ChronoUnit.DAYS);
        Map<Long, Set<String>> history = new HashMap<>();
        var matches = linksByFlat.isEmpty()
                ? sentLogRepo.findExactHistory(userIds, links)
                : sentLogRepo.findDeliveryHistory(userIds, links, linksByFlat.keySet(), since);
        for (var entry : matches) {
            Set<String> sent = history.computeIfAbsent(entry.telegramUserId(), ignored -> new HashSet<>());
            String exact = regionalLinks.get(entry.listingKey());
            if (exact != null) sent.add(exact);
            // An exact link may match even outside the repost window.
            if (!entry.sentAt().isBefore(since)) {
                sent.addAll(linksByFlat.getOrDefault(entry.flatFingerprint(), Set.of()));
            }
        }
        return history;
    }

    public boolean wasAlreadySent(Long userId, ListingDto row) {
        if (userId == null || row.link() == null || row.link().isBlank()) return true;
        if (fingerprint(row) == null) return sentLogRepo.existsByTelegramUserIdAndListingKey(userId, row.link());
        return alreadySentLinks(userId, List.of(row)).contains(row.link());
    }

    public boolean sendPremiumOffer(UserFilter user, String text, Language language) {
        if (backoff.paused() || user == null || user.getTelegramUserId() == null || text == null || text.isBlank()) {
            return false;
        }

        try {
            telegramClient.execute(SendMessage.builder()
                    .chatId(user.getTelegramUserId())
                    .text(text)
                    .replyMarkup(Keyboards.premiumContextualOfferKeyboard(language))
                    .build());
            return true;
        } catch (TelegramApiException e) {
            if (backoff.observe(e)) return false;
            if (isBlockedByUser(e.getMessage())) {
                deactivateUser(user, user.getTelegramUserId());
            } else {
                log.warn("Premium offer send failed: user={}, error={}", user.getTelegramUserId(), e.getMessage());
            }
        }
        return false;
    }

    private void sendTextFallback(Long chatId,
                                  ListingCard card,
                                  String token,
                                  String link,
                                  Language lang) throws TelegramApiException {
        telegramClient.execute(
                SendMessage.builder()
                        .chatId(chatId)
                        .text(card.text())
                        .entities(card.entities())
                        .replyMarkup(Keyboards.listingKeyboard(token, link, lang))
                        .build()
        );
    }

    private void deactivateUser(UserFilter user, Long chatId) {
        userFilterRepo.disableUnreachableSearches(chatId, Instant.now());
        user.setActive(false);
        log.info("User blocked bot, subscription disabled: {}", chatId);
    }

    private boolean isFailedPhotoCached(String url) {
        Long until = failedPhotoUrls.get(url);
        if (until == null) return false;
        if (clock.getAsLong() < until) return true;
        failedPhotoUrls.remove(url, until);
        return false;
    }

    private void rememberFailedPhoto(String url) {
        long now = clock.getAsLong();
        failedPhotoUrls.entrySet().removeIf(entry -> entry.getValue() <= now);
        // Bound memory even when many different image URLs fail.
        if (failedPhotoUrls.size() >= 2048) failedPhotoUrls.clear();
        failedPhotoUrls.put(url, now + FAILED_PHOTO_TTL_MS);
    }

    private boolean isPhotoDownloadFailure(String message) {
        if (message == null) return false;
        String lower = message.toLowerCase(java.util.Locale.ROOT);
        return lower.contains("failed to get http url content")
                || lower.contains("wrong type of the web page content")
                || lower.contains("wrong file identifier/http url specified");
    }

    private boolean hasUsablePhotoUrl(String photoUrl) {
        if (photoUrl == null || photoUrl.isBlank()) {
            return false;
        }

        String lower = photoUrl.toLowerCase();

        if (!(lower.startsWith("http://") || lower.startsWith("https://"))) {
            return true;
        }

        return !lower.contains(".html")
                && !lower.contains("placeholder")
                && !lower.contains("noimage");
    }

    private boolean isBlockedByUser(String msg) {
        if (msg == null) {
            return false;
        }

        String lower = msg.toLowerCase();
        return lower.contains("bot was blocked by the user")
                || lower.contains("user is deactivated")
                || lower.contains("chat not found");
    }

    private String displaySource(String source, Language lang) {
        if (source == null || source.isBlank()) {
            return "—";
        }

        if (OwnerSignalDetector.isVerifiedOwnerSource(source)) {
            return switch (lang) {
                case RU -> "Владелец (проверено)";
                case CZ -> "Majitel (ověřeno)";
                case EN -> "Owner (verified)";
                default -> "Власник (перевірено)";
            };
        }

        return OwnerSignalDetector.visibleSource(source);
    }

    private String ownerBadge(ListingDto listing, boolean premiumUser, Language lang) {
        if (!premiumUser || listing == null) {
            return "";
        }

        if (OwnerSignalDetector.isVerifiedOwnerListing(listing)) {
            return switch (lang) {
                case RU -> "🏡 Premium: проверено от владельца\n";
                case CZ -> "🏡 Premium: ověřeno od majitele\n";
                case EN -> "🏡 Premium: verified owner listing\n";
                default -> "🏡 Premium: перевірено від власника\n";
            };
        }

        if (!OwnerSignalDetector.isPossibleOwnerListing(listing)) {
            return "";
        }

        return switch (lang) {
            case RU -> "🔎 Premium: возможно от владельца\n";
            case CZ -> "🔎 Premium: možná přímo od majitele\n";
            case EN -> "🔎 Premium: possibly from the owner\n";
            default -> "🔎 Premium: можливо від власника\n";
        };
    }

    public String sentSourceReport(Instant now) {
        var totals = new LinkedHashMap<String, long[]>();
        for (String name : List.of("Sreality", "iDNES", "Bezrealitky", "Bazoš", "DigiReality",
                "RealFree", "Власники бота", "Інші")) totals.put(name, new long[2]);
        long day = 0, week = 0;
        for (var row : sentLogRepo.confirmedByLink(now.minus(1, ChronoUnit.DAYS), now.minus(7, ChronoUnit.DAYS), now)) {
            var pair = totals.get(deliverySource(row.link()));
            pair[0] += row.day();
            pair[1] += row.week();
            day += row.day();
            week += row.week();
        }
        var result = new StringBuilder("📩 Успішні надсилання за посиланням · 24 год / 7 днів");
        totals.forEach((name, pair) -> result.append("\n").append(name).append(" — ")
                .append(pair[0]).append(" / ").append(pair[1]));
        return result.append("\nУсього — ").append(day).append(" / ").append(week).toString();
    }

    private static String deliverySource(String link) {
        if (link.startsWith("owner:")) return "Власники бота";
        String host;
        try {
            host = java.net.URI.create(link).getHost();
        } catch (IllegalArgumentException malformed) {
            return "Інші";
        }
        if (host == null) return "Інші";
        return switch (host.toLowerCase(Locale.ROOT)) {
            case "sreality.cz", "www.sreality.cz" -> "Sreality";
            case "reality.idnes.cz", "idnes.cz", "www.idnes.cz" -> "iDNES";
            case "bezrealitky.cz", "www.bezrealitky.cz" -> "Bezrealitky";
            case "reality.bazos.cz", "bazos.cz", "www.bazos.cz" -> "Bazoš";
            case "digireality.cz", "www.digireality.cz" -> "DigiReality";
            case "realfree.cz", "www.realfree.cz" -> "RealFree";
            default -> "Інші";
        };
    }

    public long countSentSince(java.time.Instant cutoff) {
        return sentLogRepo.countBySentAtAfterAndPendingUntilIsNull(cutoff);
    }

    private String formatAddedAt(java.time.LocalDateTime time, Language lang) {
        if (time == null) {
            return "—";
        }

        java.time.LocalDate today = java.time.LocalDate.now();
        java.time.LocalDate date = time.toLocalDate();

        String todayText = switch (lang) {
            case RU -> "сегодня";
            case CZ -> "dnes";
            case EN -> "today";
            default -> "сьогодні";
        };

        String yesterdayText = switch (lang) {
            case RU -> "вчера";
            case CZ -> "včera";
            case EN -> "yesterday";
            default -> "вчора";
        };

        if (date.equals(today)) {
            return todayText;
        }

        if (date.equals(today.minusDays(1))) {
            return yesterdayText;
        }

        java.time.format.DateTimeFormatter formatter =
                java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy");

        return date.format(formatter);
    }
}
