package com.yourapp.rentbot.service;

import com.yourapp.rentbot.domain.SentLog;
import com.yourapp.rentbot.domain.UserFilter;
import com.yourapp.rentbot.i18n.Language;
import com.yourapp.rentbot.repo.SentLogRepo;
import com.yourapp.rentbot.repo.UserFilterRepo;
import com.yourapp.rentbot.service.dto.ListingDto;
import com.yourapp.rentbot.ui.Keyboards;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.send.SendPhoto;
import org.telegram.telegrambots.meta.api.objects.InputFile;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.meta.generics.TelegramClient;

@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final TelegramClient telegramClient;
    private final SentLogRepo sentLogRepo;
    private final UserFilterRepo userFilterRepo;
    private final ListingCacheService listingCacheService;
    private final RealFreeParser realFreeParser;

    private static final long FAILED_PHOTO_TTL_MS = 30 * 60 * 1000L;
    private final java.util.concurrent.ConcurrentHashMap<String, Long> failedPhotoUrls = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.function.LongSupplier clock;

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
        this.telegramClient = telegramClient;
        this.sentLogRepo = sentLogRepo;
        this.userFilterRepo = userFilterRepo;
        this.listingCacheService = listingCacheService;
        this.realFreeParser = realFreeParser;
    }

    public boolean sendIfNotSent(UserFilter user, ListingDto listing) {
        return sendIfNotSent(user, listing, false);
    }

    public boolean sendIfNotSent(UserFilter user, ListingDto listing, boolean premiumUser) {
        if (!user.isActive() && !premiumUser) {
            return false;
        }

        Long chatId = user.getTelegramUserId();
        String key = listing.link();

        if (key == null || key.isBlank()) {
            return false;
        }

        if (sentLogRepo.existsByTelegramUserIdAndListingKey(chatId, key)) {
            return false;
        }

        if (!isAvailableForDelivery(listing)) return false;

        Language lang = user.getLanguage() != null ? user.getLanguage() : Language.UA;

        String sourceLabel = switch (lang) {
            case RU -> "Источник";
            case CZ -> "Zdroj";
            case EN -> "Source";
            default -> "Джерело";
        };

        String locationLabel = switch (lang) {
            case RU -> "Локация";
            case CZ -> "Lokalita";
            case EN -> "Location";
            default -> "Локація";
        };

        String caption =
                ownerBadge(listing, premiumUser, lang) +
                "🏠 " + nvl(listing.title()) + "\n" +
                        "🏷 " + sourceLabel + ": " + displaySource(listing.source(), lang) + "\n" +
                        "💰 " + (listing.priceCzk() > 0 ? listing.priceCzk() + " Kč" : "—") + "\n" +
                        "📍 " + locationLabel + ": " + nvl(listing.locality()) + "\n" +
                        "🕒 " + formatAddedAt(listing.foundAt(), lang);

        String token = listingCacheService.put(listing);
        String link = safeUrl(listing.link());

        try {
            if (hasUsablePhotoUrl(listing.photoUrl()) && !isFailedPhotoCached(listing.photoUrl())) {
                try {
                    telegramClient.execute(
                            SendPhoto.builder()
                                    .chatId(chatId)
                                    .photo(new InputFile(listing.photoUrl()))
                                    .caption(trimCaption(caption))
                                    .replyMarkup(Keyboards.listingKeyboard(token, link, lang))
                                    .build()
                    );

                    saveSent(chatId, key);
                    return true;

                } catch (TelegramApiException e) {
                    String msg = e.getMessage();

                    if (isBlockedByUser(msg)) {
                        deactivateUser(user, chatId);
                        return false;
                    }

                    if (isPhotoDownloadFailure(msg)) {
                        rememberFailedPhoto(listing.photoUrl());
                        log.warn("Listing photo unavailable, cached for 30 minutes; falling back to text: link={}", listing.link());
                    } else {
                        log.warn("Listing photo send failed, falling back to text: link={}", listing.link(), e);
                    }
                } catch (Exception e) {
                    log.warn("Unexpected listing photo send failure, falling back to text: link={}", listing.link(), e);
                }
            }

            sendTextFallback(chatId, caption, token, link, lang);
            saveSent(chatId, key);
            return true;

        } catch (TelegramApiException e) {
            String msg = e.getMessage();

            if (isBlockedByUser(msg)) {
                deactivateUser(user, chatId);
                return false;
            }

            log.warn("Listing notification failed: link={}, error={}", listing.link(), msg, e);
        } catch (Exception e) {
            log.error("Unexpected listing notification failure: link={}", listing.link(), e);
        }

        return false;
    }

    public boolean isAvailableForDelivery(ListingDto listing) {
        if (!RealFreeParser.isRealFree(listing)) return true;
        return realFreeParser.availabilityFor(listing) == RealFreeParser.Availability.ACTIVE;
    }

    public boolean wasAlreadySent(Long userId, String listingLink) {
        return userId == null || listingLink == null || listingLink.isBlank()
                || sentLogRepo.existsByTelegramUserIdAndListingKey(userId, listingLink);
    }

    public boolean sendPremiumOffer(UserFilter user, String text, Language language) {
        if (user == null || user.getTelegramUserId() == null || text == null || text.isBlank()) {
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
            if (isBlockedByUser(e.getMessage())) {
                deactivateUser(user, user.getTelegramUserId());
            } else {
                log.warn("Premium offer send failed: user={}, error={}", user.getTelegramUserId(), e.getMessage());
            }
        }
        return false;
    }

    private void sendTextFallback(Long chatId,
                                  String caption,
                                  String token,
                                  String link,
                                  Language lang) throws TelegramApiException {
        telegramClient.execute(
                SendMessage.builder()
                        .chatId(chatId)
                        .text(caption)
                        .replyMarkup(Keyboards.listingKeyboard(token, link, lang))
                        .build()
        );
    }

    private void deactivateUser(UserFilter user, Long chatId) {
        if (!user.isActive()) {
            return;
        }

        user.setActive(false);
        userFilterRepo.save(user);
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

    private String trimCaption(String text) {
        if (text == null) {
            return "";
        }

        return text.length() <= 1024 ? text : text.substring(0, 1020) + "...";
    }

    private void saveSent(Long telegramUserId, String key) {
        SentLog log = new SentLog();
        log.setTelegramUserId(telegramUserId);
        log.setListingKey(key);
        sentLogRepo.save(log);
    }

    private String safeUrl(String url) {
        if (url == null || url.isBlank()) {
            return "https://t.me/zhytloCZ_bot";
        }
        String lower = url.toLowerCase();
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            return "https://t.me/evzen_cz";
        }
        return url;
    }

    private String nvl(String s) {
        return (s == null || s.isBlank()) ? "—" : s;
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

    public long countSentSince(java.time.Instant cutoff) {
        return sentLogRepo.countBySentAtAfter(cutoff);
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
