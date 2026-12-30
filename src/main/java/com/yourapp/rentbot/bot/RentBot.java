package com.yourapp.rentbot.bot;

import com.yourapp.rentbot.domain.FavoriteListing;
import com.yourapp.rentbot.domain.OwnerListing;
import com.yourapp.rentbot.domain.PremiumSearch;
import com.yourapp.rentbot.domain.PremiumPaymentRequest;
import com.yourapp.rentbot.domain.PremiumEvent;
import com.yourapp.rentbot.domain.Region;
import com.yourapp.rentbot.domain.RegionGroup;
import com.yourapp.rentbot.domain.ReactivationEvent;
import com.yourapp.rentbot.domain.SearchStatusEvent;
import com.yourapp.rentbot.domain.SupportEvent;
import com.yourapp.rentbot.domain.UserFilter;
import com.yourapp.rentbot.flow.FlowService;
import com.yourapp.rentbot.flow.FlowStep;
import com.yourapp.rentbot.i18n.Language;
import com.yourapp.rentbot.i18n.MessageService;
import com.yourapp.rentbot.repo.RegionGroupRepo;
import com.yourapp.rentbot.repo.RegionRepo;
import com.yourapp.rentbot.repo.SentLogRepo;
import com.yourapp.rentbot.repo.UserFilterRepo;
import com.yourapp.rentbot.service.FavoriteService;
import com.yourapp.rentbot.service.AdminStatisticsService;
import com.yourapp.rentbot.service.ListingCacheService;
import com.yourapp.rentbot.service.NotificationService;
import com.yourapp.rentbot.service.OwnerListingService;
import com.yourapp.rentbot.service.OwnerSignalDetector;
import com.yourapp.rentbot.service.OwnerListingAdminMessages;
import com.yourapp.rentbot.service.OwnerListingModerationService;
import com.yourapp.rentbot.service.ParserService;
import com.yourapp.rentbot.service.PremiumService;
import com.yourapp.rentbot.service.PremiumPaymentService;
import com.yourapp.rentbot.service.PremiumTransfers;
import com.yourapp.rentbot.service.PaymentDestinations;
import com.yourapp.rentbot.service.StarPaymentService;
import org.telegram.telegrambots.meta.api.methods.AnswerPreCheckoutQuery;
import org.telegram.telegrambots.meta.api.objects.payments.PreCheckoutQuery;
import com.yourapp.rentbot.service.PremiumMetricsService;
import com.yourapp.rentbot.service.PremiumOfferService;
import com.yourapp.rentbot.service.PremiumViewService;
import com.yourapp.rentbot.service.ReactivationMetricsService;
import com.yourapp.rentbot.service.SearchStatusMetricsService;
import com.yourapp.rentbot.service.SupportMetricsService;
import com.yourapp.rentbot.service.dto.ListingDto;
import com.yourapp.rentbot.ui.Keyboards;
import com.yourapp.rentbot.ui.ListingCard;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.longpolling.interfaces.LongPollingUpdateConsumer;
import org.telegram.telegrambots.longpolling.starter.SpringLongPollingBot;
import org.telegram.telegrambots.longpolling.util.LongPollingSingleThreadUpdateConsumer;
import org.telegram.telegrambots.meta.api.methods.AnswerCallbackQuery;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.send.SendPhoto;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageReplyMarkup;
import org.telegram.telegrambots.meta.api.objects.InputFile;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.photo.PhotoSize;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.ReplyKeyboard;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.meta.generics.TelegramClient;

import java.io.InputStream;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import static com.yourapp.rentbot.service.AdminStatisticsMessages.formatInstant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class RentBot implements SpringLongPollingBot, LongPollingSingleThreadUpdateConsumer {

    private static final Logger log = LoggerFactory.getLogger(RentBot.class);

    private final TelegramClient telegramClient;
    private final FlowService flowService;
    private final RegionRepo regionRepo;
    private final RegionGroupRepo regionGroupRepo;
    private final SentLogRepo sentLogRepo;
    private final UserFilterRepo userFilterRepo;
    private final ParserService parserService;
    private final AdminStatisticsService adminStatistics;
    private final NotificationService notificationService;
    private final OwnerListingService ownerListingService;
    private final OwnerListingAdminMessages ownerListingAdminMessages;
    private final OwnerListingModerationService ownerListingModerationService;
    private final OwnerListingFormHandler ownerListingFormHandler;
    private final FavoriteService favoriteService;
    private final ListingCacheService listingCacheService;
    private final MessageService messageService;
    private final SupportMetricsService supportMetricsService;
    private final PremiumService premiumService;
    private final StarPaymentService starPayments;
    @org.springframework.beans.factory.annotation.Autowired
    private PremiumTransfers transfers;
    private final PremiumPaymentService premiumPaymentService;
    private final PremiumMetricsService premiumMetricsService;
    private final com.yourapp.rentbot.service.SearchStopFeedbackService searchStopFeedbackService;
    private final PremiumOfferService premiumOfferService;
    private final PremiumViewService premiumViewService;
    private final ReactivationMetricsService reactivationMetricsService;
    private final SearchStatusMetricsService searchStatusMetricsService;

    private final String token;
    private final long adminId;
    private final boolean milestone1500AutoEnabled;
    private final int milestone1500AutoBatchSize;
    private final boolean inactiveReactivationAutoEnabled;
    private final int inactiveReactivationAutoBatchSize;
    private final boolean searchStatusAutoEnabled;
    private final int searchStatusAutoBatchSize;
    private final boolean premiumExpiryReminderAutoEnabled;
    private final boolean premiumSecondSearchReminderAutoEnabled;
    private final int supportMonthlyGoalCzk;
    private final AtomicBoolean milestone1500AutoRunning = new AtomicBoolean(false);
    private final AtomicBoolean inactiveReactivationAutoRunning = new AtomicBoolean(false);
    private final AtomicBoolean searchStatusAutoRunning = new AtomicBoolean(false);
    private final AtomicBoolean premiumExpiryReminderAutoRunning = new AtomicBoolean(false);
    private final AtomicBoolean premiumSecondSearchReminderAutoRunning = new AtomicBoolean(false);

    private record StopRequest(long chatId, int messageId, Instant updatedAt) {}
    private final InteractionCache<StopRequest> stopRequests = new InteractionCache<>(Duration.ofMinutes(15));

    private record SearchDraft(long chatId, int messageId, List<String> choices,
                               Region region, RegionGroup group, String layout, Integer quickPrice) {}
    private final InteractionCache<SearchDraft> searchDrafts = new InteractionCache<>(Duration.ofMinutes(30));

    private record SearchPage(List<ListingDto> rows, int index, String id, Instant premiumUntil) {}
    private final InteractionCache<SearchPage> searchCache = new InteractionCache<>(Duration.ofHours(6));
    private final InteractionCache<SearchDraft> filterEditMode = new InteractionCache<>(Duration.ofMinutes(30));
    private static final String EDIT_CITY = "CITY";
    private static final String EDIT_DISTRICT = "DISTRICT";
    private static final String EDIT_LAYOUT = "LAYOUT";

    public RentBot(
            @Value("${telegram.bot.token}") String token,
            @Value("${TELEGRAM_ADMIN_ID}") long adminId,
            TelegramClient telegramClient,
            FlowService flowService,
            RegionRepo regionRepo,
            RegionGroupRepo regionGroupRepo,
            SentLogRepo sentLogRepo,
            UserFilterRepo userFilterRepo,
            ParserService parserService,
            AdminStatisticsService adminStatistics,
            NotificationService notificationService,
            OwnerListingService ownerListingService,
            OwnerListingAdminMessages ownerListingAdminMessages,
            OwnerListingModerationService ownerListingModerationService,
            OwnerListingFormHandler ownerListingFormHandler,
            FavoriteService favoriteService,
            ListingCacheService listingCacheService,
            MessageService messageService,
            SupportMetricsService supportMetricsService,
            PremiumService premiumService,
            StarPaymentService starPayments,
            PremiumPaymentService premiumPaymentService,
            PremiumMetricsService premiumMetricsService,
            com.yourapp.rentbot.service.SearchStopFeedbackService searchStopFeedbackService,
            PremiumOfferService premiumOfferService,
            PremiumViewService premiumViewService,
            ReactivationMetricsService reactivationMetricsService,
            SearchStatusMetricsService searchStatusMetricsService,
            @Value("${rentbot.milestone1500.auto-enabled:false}") boolean milestone1500AutoEnabled,
            @Value("${rentbot.milestone1500.auto-batch-size:25}") int milestone1500AutoBatchSize,
            @Value("${rentbot.reactivation.inactive.auto-enabled:false}") boolean inactiveReactivationAutoEnabled,
            @Value("${rentbot.reactivation.inactive.auto-batch-size:50}") int inactiveReactivationAutoBatchSize,
            @Value("${rentbot.search-status.auto-enabled:false}") boolean searchStatusAutoEnabled,
            @Value("${rentbot.search-status.auto-batch-size:100}") int searchStatusAutoBatchSize,
            @Value("${rentbot.premium.expiry-reminder.auto-enabled:true}") boolean premiumExpiryReminderAutoEnabled,
            @Value("${rentbot.premium.second-search-reminder.auto-enabled:true}") boolean premiumSecondSearchReminderAutoEnabled,
            @Value("${rentbot.support.monthly-goal-czk:${RENTBOT_SUPPORT_MONTHLY_GOAL_CZK:800}}") int supportMonthlyGoalCzk
    ) {
        this.token = token;
        this.adminId = adminId;
        this.telegramClient = telegramClient;
        this.flowService = flowService;
        this.regionRepo = regionRepo;
        this.regionGroupRepo = regionGroupRepo;
        this.sentLogRepo = sentLogRepo;
        this.userFilterRepo = userFilterRepo;
        this.parserService = parserService;
        this.adminStatistics = adminStatistics;
        this.notificationService = notificationService;
        this.ownerListingService = ownerListingService;
        this.ownerListingAdminMessages = ownerListingAdminMessages;
        this.ownerListingModerationService = ownerListingModerationService;
        this.ownerListingFormHandler = ownerListingFormHandler;
        this.favoriteService = favoriteService;
        this.listingCacheService = listingCacheService;
        this.messageService = messageService;
        this.supportMetricsService = supportMetricsService;
        this.premiumService = premiumService;
        this.starPayments = starPayments;
        this.premiumPaymentService = premiumPaymentService;
        this.premiumMetricsService = premiumMetricsService;
        this.searchStopFeedbackService = searchStopFeedbackService;
        this.premiumOfferService = premiumOfferService;
        this.premiumViewService = premiumViewService;
        this.reactivationMetricsService = reactivationMetricsService;
        this.searchStatusMetricsService = searchStatusMetricsService;
        this.milestone1500AutoEnabled = milestone1500AutoEnabled;
        this.milestone1500AutoBatchSize = Math.max(1, Math.min(milestone1500AutoBatchSize, 100));
        this.inactiveReactivationAutoEnabled = inactiveReactivationAutoEnabled;
        this.inactiveReactivationAutoBatchSize = Math.max(1, Math.min(inactiveReactivationAutoBatchSize, 100));
        this.searchStatusAutoEnabled = searchStatusAutoEnabled;
        this.searchStatusAutoBatchSize = Math.max(1, Math.min(searchStatusAutoBatchSize, 100));
        this.premiumExpiryReminderAutoEnabled = premiumExpiryReminderAutoEnabled;
        this.premiumSecondSearchReminderAutoEnabled = premiumSecondSearchReminderAutoEnabled;
        this.supportMonthlyGoalCzk = Math.max(1, supportMonthlyGoalCzk);
    }

    @Override
    public String getBotToken() {
        return token;
    }

    @Override
    public LongPollingUpdateConsumer getUpdatesConsumer() {
        return this;
    }

    @PostConstruct
    public void logAutomaticBroadcastConfig() {
        log.info(
                "Milestone 1500 auto broadcast config: enabled={}, batchSize={}",
                milestone1500AutoEnabled,
                milestone1500AutoBatchSize
        );
        log.info(
                "Inactive reactivation auto broadcast config: enabled={}, batchSize={}, schedule=19:30 Europe/Prague",
                inactiveReactivationAutoEnabled,
                inactiveReactivationAutoBatchSize
        );
        log.info(
                "Search status auto broadcast config: enabled={}, batchSize={}, schedule=18:45 Europe/Prague",
                searchStatusAutoEnabled,
                searchStatusAutoBatchSize
        );
        log.info("Premium expiry reminders: enabled={}, schedule=11:00 Europe/Prague", premiumExpiryReminderAutoEnabled);
        log.info("Premium second-search reminders: enabled={}, schedule=12:00 Europe/Prague", premiumSecondSearchReminderAutoEnabled);
    }

    @Scheduled(
            fixedDelayString = "${rentbot.milestone1500.auto-delay-ms:600000}",
            initialDelayString = "${rentbot.milestone1500.auto-initial-delay-ms:120000}"
    )
    public void sendMilestone1500Automatically() {
        if (!milestone1500AutoEnabled) {
            return;
        }

        if (!milestone1500AutoRunning.compareAndSet(false, true)) {
            log.warn("Milestone 1500 auto broadcast already running, skipping...");
            return;
        }

        try {
            ReactivationResult result = sendMilestone1500Messages(milestone1500AutoBatchSize);

            log.info(
                    "Milestone 1500 auto broadcast: checked={}, sent={}, skipped={}, deactivated={}, failed={}",
                    result.checked,
                    result.sent,
                    result.skipped,
                    result.deactivated,
                    result.failed
            );
        } catch (Exception e) {
            log.error("Milestone 1500 auto broadcast failed", e);
        } finally {
            milestone1500AutoRunning.set(false);
        }
    }

    @Scheduled(
            cron = "${rentbot.reactivation.inactive.auto-cron:0 30 19 * * *}",
            zone = "${rentbot.reactivation.inactive.time-zone:Europe/Prague}"
    )
    public void sendInactiveReactivationAutomatically() {
        if (!inactiveReactivationAutoEnabled) {
            return;
        }

        if (!inactiveReactivationAutoRunning.compareAndSet(false, true)) {
            log.warn("Inactive reactivation auto broadcast already running, skipping...");
            return;
        }

        try {
            ReactivationResult result = sendInactiveReactivationMessages(inactiveReactivationAutoBatchSize);
            log.info(
                    "Inactive reactivation auto broadcast: checked={}, sent={}, skipped={}, deactivated={}, failed={}",
                    result.checked,
                    result.sent,
                    result.skipped,
                    result.deactivated,
                    result.failed
            );
        } catch (Exception e) {
            log.error("Inactive reactivation auto broadcast failed", e);
        } finally {
            inactiveReactivationAutoRunning.set(false);
        }
    }

    @Scheduled(
            cron = "${rentbot.search-status.auto-cron:0 45 18 * * *}",
            zone = "${rentbot.search-status.time-zone:Europe/Prague}"
    )
    public void sendSearchStatusAutomatically() {
        if (!searchStatusAutoEnabled) {
            return;
        }

        if (!searchStatusAutoRunning.compareAndSet(false, true)) {
            log.warn("Search status auto broadcast already running, skipping...");
            return;
        }

        try {
            ReactivationResult result = sendSearchStatusMessages(searchStatusAutoBatchSize);
            log.info(
                    "Search status auto broadcast: checked={}, sent={}, skipped={}, deactivated={}, failed={}",
                    result.checked, result.sent, result.skipped, result.deactivated, result.failed
            );
        } catch (Exception e) {
            log.error("Search status auto broadcast failed", e);
        } finally {
            searchStatusAutoRunning.set(false);
        }
    }

    @Scheduled(cron = "${rentbot.premium.expiry-reminder.cron:0 0 11 * * *}", zone = "${rentbot.premium.expiry-reminder.time-zone:Europe/Prague}")
    public void sendPremiumExpiryRemindersAutomatically() {
        if (!premiumExpiryReminderAutoEnabled || !premiumExpiryReminderAutoRunning.compareAndSet(false, true)) {
            return;
        }
        try {
            Instant now = Instant.now();
            List<UserFilter> users = userFilterRepo.findPremiumExpiryReminderCandidates(now.plusSeconds(2 * 24 * 60 * 60), now.plusSeconds(3 * 24 * 60 * 60));
            int sent = 0;
            for (UserFilter user : users) {
                try {
                    Language language = user.getLanguage() == null ? Language.UA : user.getLanguage();
                    send(user.getTelegramUserId(), premiumExpiryReminderText(language, user.getPremiumUntil()), Keyboards.premiumRenewalKeyboard(language));
                    userFilterRepo.markPremiumExpiry(user.getTelegramUserId(), user.getPremiumUntil(), now);
                    sent++;
                } catch (Exception e) {
                    log.warn("Could not send Premium expiry reminder user={}", user.getTelegramUserId(), e);
                }
            }
            log.info("Premium expiry reminders: candidates={}, sent={}", users.size(), sent);
        } finally {
            premiumExpiryReminderAutoRunning.set(false);
        }
    }

    @Scheduled(cron = "${rentbot.premium.second-search-reminder.cron:0 0 12 * * *}", zone = "${rentbot.premium.second-search-reminder.time-zone:Europe/Prague}")
    public void sendPremiumSecondSearchRemindersAutomatically() {
        if (!premiumSecondSearchReminderAutoEnabled || !premiumSecondSearchReminderAutoRunning.compareAndSet(false, true)) return;
        try {
            Instant now = Instant.now();
            List<UserFilter> candidates = userFilterRepo.findPremiumSecondSearchReminderCandidates(now, now.minusSeconds(24 * 60 * 60));
            int sent = 0;
            for (UserFilter user : candidates) {
                try {
                    Language language = user.getLanguage() == null ? Language.UA : user.getLanguage();
                    send(user.getTelegramUserId(), premiumSecondSearchReminderText(language), Keyboards.premiumActiveKeyboard(language));
                    userFilterRepo.markSecondSearchReminder(user.getTelegramUserId(), user.getPremiumUntil(), now);
                    sent++;
                } catch (Exception e) {
                    log.warn("Could not send Premium second-search reminder user={}", user.getTelegramUserId(), e);
                }
            }
            log.info("Premium second-search reminders: candidates={}, sent={}", candidates.size(), sent);
        } finally {
            premiumSecondSearchReminderAutoRunning.set(false);
        }
    }

    // Pre-checkout has a 10-second deadline. Do not queue it behind manual property searches.
    @Override
    public void consume(List<Update> updates) {
        for (Update update : updates) {
            if (update.hasPreCheckoutQuery()) consume(update);
            else LongPollingSingleThreadUpdateConsumer.super.consume(List.of(update));
        }
    }

    private void answerCheckout(PreCheckoutQuery query) throws TelegramApiException {
        boolean ok = false;
        try {
            ok = starPayments.accepts(query);
        } catch (RuntimeException e) {
            log.error("Stars checkout validation failed", e);
        }
        var answer = AnswerPreCheckoutQuery.builder().preCheckoutQueryId(query.getId()).ok(ok);
        if (!ok) {
            String language = query.getFrom() == null ? null : query.getFrom().getLanguageCode();
            answer.errorMessage(switch (language == null ? "" : language) {
                case "uk" -> "Не вдалося перевірити рахунок. Відкрийте Premium ще раз.";
                case "ru" -> "Не удалось проверить счёт. Откройте Premium ещё раз.";
                case "cs" -> "Fakturu nelze ověřit. Otevřete Premium znovu.";
                default -> "Unable to validate this invoice. Open Premium again.";
            });
        }
        telegramClient.execute(answer.build());
        // Always answer checkout before writing analytics.
        if (query.getFrom() != null) {
            premiumMetricsService.record(query.getFrom().getId(), ok
                    ? PremiumEvent.Type.STARS_CHECKOUT_OK : PremiumEvent.Type.STARS_CHECKOUT_REJECTED);
        }
    }

    private void completeStarPayment(Update update) throws TelegramApiException {
        var message = update.getMessage();
        var payment = message.getSuccessfulPayment();
        long userId = message.getFrom().getId();
        try {
            if (message.getChatId() != userId) throw new IllegalArgumentException("Expected private payment");
            if (!starPayments.settle(userId, payment)) return;
        } catch (RuntimeException e) {
            premiumMetricsService.record(userId, PremiumEvent.Type.STARS_REVIEW);
            log.error("Stars payment needs reconciliation user={} invoice={}", userId, payment.getInvoicePayload(), e);
            try {
                send(adminId, "⚠️ Потрібна перевірка оплати Stars\nID " + userId
                        + "\nInvoice " + payment.getInvoicePayload() + "\nCharge " + payment.getTelegramPaymentChargeId(), null);
            } finally {
                send(userId, "/paysupport · @evzen_cz\n" + payment.getTelegramPaymentChargeId(), null);
            }
            return;
        }
        premiumMetricsService.record(userId, PremiumEvent.Type.APPROVED);
        Language language = getUserLanguage(userId);
        send(userId, premiumViewService.activated(language), Keyboards.premiumActiveKeyboard(language));
    }

    @Override
    public void consume(Update update) {
        try {
            if (update.hasPreCheckoutQuery()) {
                answerCheckout(update.getPreCheckoutQuery());
            } else if (update.hasMessage() && update.getMessage().hasSuccessfulPayment()) {
                completeStarPayment(update);
            } else if (update.hasMessage() && update.getMessage().hasText()) {
                onText(update);
            } else if (update.hasMessage() && update.getMessage().hasPhoto()) {
                onPhoto(update);
            } else if (update.hasCallbackQuery()) {
                onCallback(update);
            }
        } catch (Exception e) {
            log.error("Unhandled Telegram update", e);
        }
    }

    private void onText(Update update) throws TelegramApiException {
        long chatId = update.getMessage().getChatId();
        long userId = update.getMessage().getFrom().getId();
        String text = update.getMessage().getText().trim();
        Language lang = getUserLanguage(userId);

        if (text.equalsIgnoreCase("/paysupport") || text.equalsIgnoreCase("/terms")) {
            send(chatId, text.equalsIgnoreCase("/terms") ? premiumViewService.terms(lang)
                    : premiumViewService.paymentSupport(lang), null);
            return;
        }
        if (chatId == userId && text.equalsIgnoreCase("/start share")) {
            premiumMetricsService.record(userId, PremiumEvent.Type.SHARE_LINK_START);
            text = "/start";
        }
        if (text.equalsIgnoreCase("/start premium")) {
            showPremium(chatId, userId, flowService.getOrCreate(userId), lang);
            return;
        }

        if (text.equals(Keyboards.moreMenuLabel(lang))) {
            showMoreMenu(chatId, lang);
            return;
        }

        // Old pilot entry points keep leading back to the supported menu.
        if (text.equalsIgnoreCase("/widget") || text.equalsIgnoreCase("/app")) {
            send(chatId, msg(userId, "menu.title"), Keyboards.persistentNavKeyboard(lang));
            return;
        }

        if (text.equalsIgnoreCase("/add_owner_listing")) {
            sendOwnerListingFormResult(chatId, ownerListingFormHandler.start(userId, update.getMessage().getFrom().getUserName(), lang), lang);
            return;
        }

        if (text.equalsIgnoreCase("/cancel") && ownerListingFormHandler.hasDraft(userId)) {
            sendOwnerListingFormResult(chatId, ownerListingFormHandler.cancel(userId, lang), lang);
            return;
        }

        if (ownerListingFormHandler.hasDraft(userId) && !isPersistentMenuText(text)) {
            sendOwnerListingFormResult(chatId, ownerListingFormHandler.handleText(userId, text, lang), lang);
            return;
        }

        if (ownerListingFormHandler.hasDraft(userId)) {
            ownerListingFormHandler.discard(userId);
        }

        if (AdminCommand.isAdminText(text)) {
            if (chatId != adminId || userId != adminId) {
                send(chatId, msg(userId, "access.denied"), Keyboards.persistentNavKeyboard(lang));
                return;
            }
            handleAdminCommand(chatId, text, lang);
            return;
        }

        if (text.equalsIgnoreCase("/language")
                || text.equals("🌐 Мова / Language")
                || text.equals("🌐 Язык / Language")
                || text.equals("🌐 Jazyk / Language")
                || text.equals("🌐 Language")) {
            send(chatId, messageService.get(lang, "language.choose"), Keyboards.languageKeyboard());
            return;
        }

        if (text.equals("🤝 Інші сервіси")
                || text.equals("🤝 Другие сервисы")
                || text.equals("🤝 Další služby")
                || text.equals("🤝 Other services")
                || text.equals("📦 Інші сервіси")
                || text.equals("📦 Другие сервисы")
                || text.equals("📦 Další služby")
                || text.equals("📦 Other services")) {

            showServices(chatId, lang);
            return;
        }

        if (text.equals(msg(userId, "menu.new.search"))
                || text.equals("🔄 Новий пошук")
                || text.equals("🔄 Новый поиск")
                || text.equals("🔄 Nové hledání")
                || text.equals("🔄 New search")) {
            startMainEdit(chatId, userId, lang, null, FlowStep.CITY);
            return;
        }

        if (text.equals(msg(userId, "menu.my.filter"))
                || text.equals("📋 Мій фільтр")
                || text.equals("📋 Мой фильтр")
                || text.equals("📋 Můj filtr")
                || text.equals("📋 My filter")) {
            UserFilter f = userFilterRepo.findFullById(userId)
                    .orElseGet(() -> flowService.getOrCreate(userId));
            showSearches(chatId, f, lang);
            return;
        }

        if (text.equals(msg(userId, "menu.favorites"))) {
            showFavorites(chatId, userId);
            return;
        }

        if (text.equals(msg(userId, "menu.stop.search"))) {
            filterEditMode.remove(userId);
            UserFilter f = userFilterRepo.findFullById(userId)
                    .orElseGet(() -> flowService.getOrCreate(userId));

            if (!f.isActive()) {
                send(chatId, msg(userId, "search.stopped.already"), Keyboards.persistentNavKeyboard(lang));
                return;
            }
            promptStop(chatId, userId, f, lang);
            return;
        }

        if (text.equals(msg(userId, "menu.share.bot"))) {
            send(chatId, msg(userId, "share.text"), Keyboards.shareBotKeyboard(lang));
            return;
        }

        if (text.equals("🚗 Знайти авто")
                || text.equals("🚗 Найти авто")
                || text.equals("🚗 Najít auto")
                || text.equals("🚗 Find a car")) {
            send(chatId, "🚗 Знайди своє авто в Чехії!\n\n👉 @CarRadarCZ_bot", Keyboards.persistentNavKeyboard(lang));
            return;
        }

        if (text.equals("🏠 Додати житло")
                || text.equals("🏠 Добавить жильё")
                || text.equals("🏠 Přidat bydlení")
                || text.equals("🏠 Add listing")
                || text.equals("🏠 Додати житло від власника")
                || text.equals("🏠 Добавить жильё от собственника")
                || text.equals("🏠 Přidat nabídku od majitele")
                || text.equals("🏠 Add owner listing")) {
            sendOwnerListingFormResult(chatId, ownerListingFormHandler.start(userId, update.getMessage().getFrom().getUserName(), lang), lang);
            return;
        }

        if (text.equals("💎 Преміум")
                || text.equals("💎 Премиум")
                || text.equals("💎 Premium")) {
            showPremium(chatId, userId, flowService.getOrCreate(userId), lang);
            return;
        }

        if (text.equals(msg(userId, "menu.support.project"))
                || text.equals("💙 Підтримати бота")
                || text.equals("💙 Поддержать бота")
                || text.equals("💙 Podpořit bota")
                || text.equals("💙 Support the bot")) {
            showSupport(chatId, userId, lang);
            return;
        }

        if (text.equalsIgnoreCase("/menu")) {
            send(chatId, msg(userId, "menu.title"), Keyboards.persistentNavKeyboard(lang));
            return;
        }

        if (text.equalsIgnoreCase("/start")) {
            UserFilter f = flowService.getOrCreate(userId);

            if (!f.isOnboarded()) {
                sendWelcome(chatId);
                return;
            }
            if (hasCompletedSearch(f)) {
                send(chatId, msg(userId, "menu.title"), Keyboards.persistentNavKeyboard(lang));
                return;
            }

            resumeSetup(chatId, userId, userFilterRepo.findFullById(userId).orElse(f), lang);
            return;
        }

        if (text.equalsIgnoreCase("/test")
                || text.equals("🔍 Перевірити нові")
                || text.equals("🔍 Проверить новые")
                || text.equals("🔍 Zkontrolovat nové")
                || text.equals("🔍 Check new")
                || text.equals("🔍 Нові квартири")
                || text.equals("🔍 Новые квартиры")
                || text.equals("🔍 Nové byty")
                || text.equals("🔍 New listings")) {
            showFreshListings(chatId, userId, lang, Keyboards.persistentNavKeyboard(lang),
                    "search.test.empty", "search.error");
            return;
        }

        if (text.equals("🚗 Пошук авто")
                || text.equals("🚗 Поиск авто")
                || text.equals("🚗 Hledání auta")
                || text.equals("🚗 Car search")) {

            send(chatId,
                    "👉 https://t.me/CarRadarCZ_bot",
                    Keyboards.persistentNavKeyboard(lang));
            return;
        }

        if (text.equals("⬅️ Назад")
                || text.equals("⬅️ Zpět")
                || text.equals("⬅️ Back")) {

            send(chatId,
                    msg(userId, "menu.title"),
                    Keyboards.persistentNavKeyboard(lang));
            return;
        }

        send(chatId, msg(userId, "unknown.command"), Keyboards.persistentNavKeyboard(lang));
    }

    private void showMoreMenu(long chatId, Language lang) throws TelegramApiException {
        send(chatId, switch (lang) {
            case RU -> "Ещё";
            case CZ -> "Více";
            case EN -> "More";
            default -> "Ще";
        }, Keyboards.moreMenuKeyboard(lang));
    }

    private void showServices(long chatId, Language lang) throws TelegramApiException {
        send(chatId, switch (lang) {
            case RU -> "Другие полезные сервисы:";
            case CZ -> "Další užitečné služby:";
            case EN -> "Other useful services:";
            default -> "Інші корисні сервіси:";
        }, Keyboards.servicesInlineKeyboard(lang));
    }

    private boolean isPersistentMenuText(String text) {
        return text.equalsIgnoreCase("/start")
                || text.equalsIgnoreCase("/menu")
                || text.equalsIgnoreCase("/language")
                || text.equalsIgnoreCase("/test")
                || text.equals("🔄 Новий пошук")
                || text.equals("🔄 Новый поиск")
                || text.equals("🔄 Nové hledání")
                || text.equals("🔄 New search")
                || text.equals("⚙️ Налаштувати пошук")
                || text.equals("⚙️ Настроить поиск")
                || text.equals("⚙️ Nastavit hledání")
                || text.equals("⚙️ Set up search")
                || text.equals("📋 Мій фільтр")
                || text.equals("📋 Мой фильтр")
                || text.equals("📋 Můj filtr")
                || text.equals("📋 My filter")
                || text.equals("📋 Мій пошук")
                || text.equals("📋 Мой поиск")
                || text.equals("📋 Moje hledání")
                || text.equals("📋 My search")
                || text.equals("🔍 Нові квартири")
                || text.equals("🔍 Новые квартиры")
                || text.equals("🔍 Nové byty")
                || text.equals("🔍 New listings")
                || text.equals("🔍 Перевірити нові")
                || text.equals("🔍 Проверить новые")
                || text.equals("🔍 Zkontrolovat nové")
                || text.equals("🔍 Check new")
                || text.equals("⭐ Обране")
                || text.equals("⭐ Избранное")
                || text.equals("⭐ Oblíbené")
                || text.equals("⭐ Favorites")
                || text.equals("🏠 Додати житло")
                || text.equals("🏠 Добавить жильё")
                || text.equals("🏠 Přidat bydlení")
                || text.equals("🏠 Add listing")
                || text.equals("💎 Преміум")
                || text.equals("💎 Премиум")
                || text.equals("💎 Premium")
                || text.equals("💙 Підтримати бота")
                || text.equals("💙 Поддержать бота")
                || text.equals("💙 Podpořit bota")
                || text.equals("💙 Support the bot")
                || text.equals("🌐 Мова / Language")
                || text.equals("🌐 Язык / Language")
                || text.equals("🌐 Jazyk / Language")
                || text.equals("🌐 Language")
                || text.equals("🤝 Інші сервіси")
                || text.equals("🤝 Другие сервисы")
                || text.equals("🤝 Další služby")
                || text.equals("🤝 Other services")
                || text.equals("📦 Інші сервіси")
                || text.equals("📦 Другие сервисы")
                || text.equals("📦 Další služby")
                || text.equals("📦 Other services");
    }

    private void onPhoto(Update update) throws TelegramApiException {
        long chatId = update.getMessage().getChatId();
        long userId = update.getMessage().getFrom().getId();
        Language lang = getUserLanguage(userId);
        if (!ownerListingFormHandler.hasDraft(userId)) {
            return;
        }
        List<PhotoSize> photos = update.getMessage().getPhoto();
        String photoFileId = photos == null || photos.isEmpty() ? null : photos.get(photos.size() - 1).getFileId();
        sendOwnerListingFormResult(chatId, ownerListingFormHandler.handlePhoto(userId, photoFileId, lang), lang);
    }

    private void sendOwnerListingFormResult(long chatId,
                                            OwnerListingFormHandler.Result result,
                                            Language lang) throws TelegramApiException {
        if (result == null) {
            return;
        }
        send(chatId, result.text(), result.keyboard() == OwnerListingFormHandler.ReplyKeyboard.CONFIRM
                ? Keyboards.ownerListingConfirmKeyboard(lang)
                : Keyboards.persistentNavKeyboard(lang));
        if (result.submittedListing() != null) {
            try {
                sendOwnerListingToAdmin(result.submittedListing());
            } catch (Exception e) {
                log.warn("Owner listing admin notification failed for listing={}", result.submittedListing().getId(), e);
            }
        }
    }

    private void sendOwnerListingsList(long chatId, int limit) throws TelegramApiException {
        List<OwnerListing> listings = ownerListingService.listRecent(limit);
        if (listings.isEmpty()) {
            send(chatId, ownerListingAdminMessages.emptyList(), Keyboards.persistentNavKeyboard(Language.UA));
            return;
        }

        send(chatId,
                ownerListingAdminMessages.listHeader(listings.size()),
                Keyboards.persistentNavKeyboard(Language.UA));

        for (OwnerListing listing : listings) {
            boolean approved = listing.getStatus() == OwnerListing.Status.APPROVED;
            send(chatId,
                    ownerListingAdminMessages.summary(listing),
                    Keyboards.ownerListingAdminKeyboard(listing.getId(), approved));
        }
    }

    private void showOwnerListingById(long chatId, Long listingId, Language lang) throws TelegramApiException {
        if (listingId == null) {
            send(chatId, ownerListingAdminMessages.idRequired("admin_owner_view"), Keyboards.persistentNavKeyboard(lang));
            return;
        }

        Optional<OwnerListing> listing = ownerListingService.findById(listingId);
        if (listing.isEmpty()) {
            send(chatId, ownerListingAdminMessages.notFound(listingId), Keyboards.persistentNavKeyboard(lang));
            return;
        }

        sendOwnerListingAdminView(chatId, listing.get());
    }

    private void archiveOwnerListingById(long chatId, Long listingId, Language lang) throws TelegramApiException {
        if (listingId == null) {
            send(chatId, ownerListingAdminMessages.idRequired("admin_owner_archive"), Keyboards.persistentNavKeyboard(lang));
            return;
        }

        Optional<OwnerListing> archived = ownerListingModerationService.archive(listingId);
        if (archived.isEmpty()) {
            send(chatId, ownerListingAdminMessages.notFound(listingId), Keyboards.persistentNavKeyboard(lang));
            return;
        }

        send(chatId, ownerListingAdminMessages.archived(archived.get()), Keyboards.persistentNavKeyboard(lang));
    }

    private void sendOwnerListingAdminView(long chatId, OwnerListing listing) throws TelegramApiException {
        boolean approved = listing.getStatus() == OwnerListing.Status.APPROVED;
        String text = ownerListingAdminMessages.details(listing);

        if (ownerListingAdminMessages.hasPhoto(listing)) {
            try {
                telegramClient.execute(
                        SendPhoto.builder()
                                .chatId(chatId)
                                .photo(new InputFile(listing.getPhotoFileId()))
                                .caption(trimCaption(text))
                                .replyMarkup(Keyboards.ownerListingAdminKeyboard(listing.getId(), approved))
                                .build()
                );
                return;
            } catch (Exception e) {
                log.warn("Owner listing admin view photo failed, falling back to text: listing={}", listing.getId(), e);
            }
        }

        send(chatId, text, Keyboards.ownerListingAdminKeyboard(listing.getId(), approved));
    }

    private void sendOwnerListingToAdmin(OwnerListing listing) throws TelegramApiException {
        String text = ownerListingAdminMessages.moderationRequest(listing);

        if (ownerListingAdminMessages.hasPhoto(listing)) {
            try {
                telegramClient.execute(
                        SendPhoto.builder()
                                .chatId(adminId)
                                .photo(new InputFile(listing.getPhotoFileId()))
                                .caption(trimCaption(text))
                                .replyMarkup(Keyboards.ownerListingModerationKeyboard(listing.getId()))
                                .build()
                );
                return;
            } catch (Exception e) {
                log.warn("Owner listing photo notification failed, falling back to text: listing={}", listing.getId(), e);
            }
        }

        send(adminId, text, Keyboards.ownerListingModerationKeyboard(listing.getId()));
    }

    private void notifyOwnerListingAuthor(OwnerListing listing, boolean approved) {
        if (listing.getCreatedByTelegramId() == null) {
            return;
        }

        Language lang = getUserLanguage(listing.getCreatedByTelegramId());
        String text = ownerListingAdminMessages.authorNotification(lang, approved);

        try {
            send(listing.getCreatedByTelegramId(), text, Keyboards.persistentNavKeyboard(lang));
        } catch (Exception e) {
            log.warn("Owner listing author notification failed: listing={}, user={}",
                    listing.getId(), listing.getCreatedByTelegramId(), e);
        }
    }

    private OwnerListing approvedOwner(String rawId) {
        Long id = parseLongOrNull(rawId);
        if (id == null) return null;
        return ownerListingService.findById(id)
                .filter(row -> row.getStatus() == OwnerListing.Status.APPROVED).orElse(null);
    }

    private String unavailableOwner(Language lang) {
        return switch (lang) {
            case UA -> "Оголошення вже недоступне.";
            case RU -> "Объявление больше недоступно.";
            case CZ -> "Inzerát už není dostupný.";
            case EN -> "This listing is no longer available.";
        };
    }

    private void onCallback(Update update) throws TelegramApiException {
        long chatId = update.getCallbackQuery().getMessage().getChatId();
        long userId = update.getCallbackQuery().getFrom().getId();
        String data = update.getCallbackQuery().getData();
        String callbackId = update.getCallbackQuery().getId();

        if ("WIDGET:OPEN".equals(data)) {
            answerCallback(callbackId);
            send(chatId, msg(userId, "menu.title"), Keyboards.persistentNavKeyboard(getUserLanguage(userId)));
            return;
        }

        boolean favoriteAddCallback = data.startsWith("FAV:ADD:");

        if (!favoriteAddCallback) {
            answerCallback(callbackId);
        }

        // Keep the payment button usable when reading the terms or asking for help.
        String paymentInfo = switch (data) {
            case "PREMIUM:STARS_HELP" -> premiumViewService.starsHelp(getUserLanguage(userId));
            case "PREMIUM:TERMS" -> premiumViewService.terms(getUserLanguage(userId));
            case "PREMIUM:SUPPORT" -> premiumViewService.paymentSupport(getUserLanguage(userId));
            default -> null;
        };
        if (paymentInfo != null) {
            send(chatId, paymentInfo, null);
            return;
        }

        if (data.startsWith("PREMIUM:PAYMENT_") && (chatId != adminId || userId != adminId)) return;
        if (data.startsWith("BANK:") || data.equals("PREMIUM:PAY")) {
            if (chatId != userId) return;

            if (data.equals("PREMIUM:PAY") && premiumPaymentService.pending(userId)) {
                send(chatId, PremiumTransfers.pending(getUserLanguage(userId)), null);
                return;
            }
            handlePaymentChoice(chatId, data, getUserLanguage(userId));

            if (data.equals("PREMIUM:PAY")) {
                premiumMetricsService.record(
                        userId, PremiumEvent.Type.OPENED
                );
            }

            disableInlineKeyboard(update);
            return;
        }

        boolean premiumEntry = switch (data) {
            case "PREMIUM:REQUEST", "PREMIUM:SEARCH_INFO", "PREMIUM:CONTEXTUAL_OFFER" -> true;
            default -> data.startsWith("PREMIUM:METHOD:");
        };
        boolean searchEdit = data.startsWith("PREMIUM:REGION:") || data.startsWith("PREMIUM:GROUP:")
                || data.startsWith("PREMIUM:LAYOUT:") || data.startsWith("PREMIUM:PRICE:")
                || data.equals("PREMIUM:CANCEL_EDIT");
        // Keep payment buttons available for retry until Telegram accepts the next screen.
        if (!data.startsWith("LISTING:") && !favoriteAddCallback && !premiumEntry && !searchEdit && !data.startsWith("MAIN:")
                && !data.equals("PREMIUM:STARS") && !data.equals("PREMIUM:SETUP")) {
            disableInlineKeyboard(update);
        }

        UserFilter f = userFilterRepo.findFullById(userId)
                .orElseGet(() -> flowService.getOrCreate(userId));

        Language lang = getUserLanguage(userId);

        if (data.startsWith("MAIN:")) {
            editMainSearch(chatId, userId, update.getCallbackQuery().getMessage().getMessageId(), data, f, lang);
            disableInlineKeyboard(update);
            return;
        }

        if (data.startsWith("LISTING:OWNER:")) {
            OwnerListing owner = approvedOwner(data.substring("LISTING:OWNER:".length()));
            if (owner == null) {
                send(chatId, unavailableOwner(lang), null);
            } else {
                String description = owner.getDescription();
                send(chatId, owner.getTitle()
                        + (description == null || description.isBlank() ? "" : "\n\n" + description)
                        + ListingCard.contactLine(owner.getContact(), lang), null);
            }
            return;
        }

        if (premiumEntry) {
            if (data.equals("PREMIUM:CONTEXTUAL_OFFER")) {
                premiumMetricsService.record(userId, PremiumEvent.Type.CONTEXTUAL_OFFER_CLICKED);
            } else if (data.equals("PREMIUM:SEARCH_INFO")) {
                premiumMetricsService.record(userId, PremiumEvent.Type.SECOND_SEARCH_OFFER_CLICKED);
            }
            sendPremiumIntro(chatId, userId, lang);
            disableInlineKeyboard(update);
            return;
        }

        if (data.equals("PREMIUM:MANAGE_SEARCHES")) {
            showSearches(chatId, f, lang);
            return;
        }

        if (data.equals("PREMIUM:STARS")) {
            if (chatId != userId) return;
            if (premiumPaymentService != null && premiumPaymentService.pending(userId)) {
                send(chatId, PremiumTransfers.pending(lang), null);
                return;
            }
            premiumMetricsService.record(userId, PremiumEvent.Type.STARS_CLICKED);
            try {
                telegramClient.execute(starPayments.issue(userId, lang));
            } catch (TelegramApiException | RuntimeException e) {
                premiumMetricsService.record(userId, PremiumEvent.Type.STARS_INVOICE_FAILED);
                log.warn("Stars invoice send failed user={}", userId, e);
                send(chatId, premiumViewService.invoiceFailed(lang), Keyboards.premiumPaymentMethodsKeyboard(lang, transferMethods(), premiumViewService));
                disableInlineKeyboard(update);
                return;
            }
            disableInlineKeyboard(update);
            premiumMetricsService.record(userId, PremiumEvent.Type.STARS_INVOICE_SENT);
            premiumMetricsService.record(userId, PremiumEvent.Type.PAYMENT_METHOD_SELECTED);
            return;
        }
        if (data.startsWith("PREMIUM:PAID:")) {
            send(chatId, premiumViewService.paymentSupport(lang), null);
            return;
        }

        if (data.startsWith("PREMIUM:APPROVE:")) {
            if (chatId != adminId) {
                send(chatId, msg(userId, "access.denied"), Keyboards.persistentNavKeyboard(lang));
                return;
            }
            send(chatId, "ℹ️ Ця застаріла дія не змінює Premium. Використовуйте актуальну платіжну заявку.", Keyboards.persistentNavKeyboard(lang));
            return;
        }

        if (data.startsWith("PREMIUM:PAYMENT_APPROVE:")) {
            if (chatId != adminId) return;
            Long requestId = parseLongOrNull(data.substring("PREMIUM:PAYMENT_APPROVE:".length()));
            if (requestId == null) return;
            var approvedUserId = premiumPaymentService.approve(requestId);
            if (approvedUserId.isEmpty()) { send(chatId, "ℹ️ Ця заявка вже оброблена або не знайдена.", Keyboards.persistentNavKeyboard(lang)); return; }
            premiumMetricsService.record(approvedUserId.get(), PremiumEvent.Type.APPROVED);
            reportPaymentDecision(chatId, requestId, approvedUserId.get(), true, lang);
            return;
        }

        if (data.startsWith("PREMIUM:PAYMENT_REJECT:")) {
            if (chatId != adminId) return;
            Long requestId = parseLongOrNull(data.substring("PREMIUM:PAYMENT_REJECT:".length()));
            if (requestId == null) return;
            var rejectedUserId = premiumPaymentService.reject(requestId);
            if (rejectedUserId.isEmpty()) {
                send(chatId, "ℹ️ Ця заявка вже оброблена або не знайдена.", Keyboards.persistentNavKeyboard(lang));
                return;
            }
            premiumMetricsService.record(rejectedUserId.get(), PremiumEvent.Type.REJECTED);
            reportPaymentDecision(chatId, requestId, rejectedUserId.get(), false, lang);
            return;
        }

        if (data.startsWith("PREMIUM:REJECT:")) {
            if (chatId == adminId) {
                send(chatId, "ℹ️ Ця стара заявка більше не використовується.", Keyboards.persistentNavKeyboard(lang));
            }
            return;
        }

        if (data.equals("PREMIUM:SETUP")) {
            if (!premiumService.isActive(f)) {
                sendPremiumIntro(chatId, userId, lang);
            } else {
                promptSecondSearch(chatId, userId, lang, premiumViewService.chooseRegion(lang),
                        Keyboards.premiumRegionsKeyboard(regionRepo.findAll()), null, null, null);
            }
            disableInlineKeyboard(update);
            return;
        }

        if (data.equals("SEARCH:LIST")) {
            showSearches(chatId, f, lang);
            return;
        }

        if (data.equals("SEARCH:MAIN")) {
            UserFilter fullFilter = userFilterRepo.findFullById(userId).orElseGet(() -> f);
            send(chatId, flowService.pretty(fullFilter, lang), Keyboards.filterActionsKeyboard(lang, resumeAction(fullFilter)));
            return;
        }

        if (data.equals("SEARCH:PREMIUM")) {
            if (!premiumService.isActive(f)) {
                sendPremiumIntro(chatId, userId, lang);
                return;
            }
            PremiumSearch search = premiumService.findActiveSearch(userId).orElse(null);
            if (search == null) {
                send(chatId, premiumViewService.searchNotConfigured(lang), Keyboards.searchesKeyboard(false, lang));
            } else {
                send(chatId, premiumViewService.searchReady(lang, search), Keyboards.premiumSearchActionsKeyboard(lang));
            }
            return;
        }

        if (searchEdit) {
            editSecondSearch(chatId, userId, update.getCallbackQuery().getMessage().getMessageId(), data, f, lang);
            disableInlineKeyboard(update);
            return;
        }

        if (data.equals("OWNER:SUBMIT")) {
            sendOwnerListingFormResult(chatId, ownerListingFormHandler.submit(userId, lang), lang);
            return;
        }

        if (data.equals("OWNER:CANCEL")) {
            sendOwnerListingFormResult(chatId, ownerListingFormHandler.cancel(userId, lang), lang);
            return;
        }

        if (data.startsWith("OWNER:APPROVE:")) {
            if (chatId != adminId) {
                send(chatId, msg(userId, "access.denied"), Keyboards.persistentNavKeyboard(lang));
                return;
            }

            Long listingId = parseLongOrNull(data.substring("OWNER:APPROVE:".length()));
            Optional<OwnerListing> approved = ownerListingModerationService.approvePending(listingId);
            if (approved.isEmpty()) {
                send(chatId, ownerListingAdminMessages.alreadyProcessed(), Keyboards.persistentNavKeyboard(lang));
                return;
            }

            OwnerListing approvedListing = approved.get();
            send(chatId, ownerListingAdminMessages.approved(approvedListing), Keyboards.persistentNavKeyboard(lang));
            notifyOwnerListingAuthor(approvedListing, true);
            return;
        }

        if (data.startsWith("OWNER:REJECT:")) {
            if (chatId != adminId) {
                send(chatId, msg(userId, "access.denied"), Keyboards.persistentNavKeyboard(lang));
                return;
            }

            Long listingId = parseLongOrNull(data.substring("OWNER:REJECT:".length()));
            Optional<OwnerListing> archived = ownerListingModerationService.rejectPending(listingId);
            if (archived.isEmpty()) {
                send(chatId, ownerListingAdminMessages.alreadyProcessed(), Keyboards.persistentNavKeyboard(lang));
                return;
            }

            OwnerListing archivedListing = archived.get();
            send(chatId, ownerListingAdminMessages.rejected(archivedListing), Keyboards.persistentNavKeyboard(lang));
            notifyOwnerListingAuthor(archivedListing, false);
            return;
        }

        if (data.startsWith("OWNER:VIEW:")) {
            if (chatId != adminId) {
                send(chatId, msg(userId, "access.denied"), Keyboards.persistentNavKeyboard(lang));
                return;
            }

            Long listingId = parseLongOrNull(data.substring("OWNER:VIEW:".length()));
            showOwnerListingById(chatId, listingId, lang);
            return;
        }

        if (data.startsWith("OWNER:ARCHIVE:")) {
            if (chatId != adminId) {
                send(chatId, msg(userId, "access.denied"), Keyboards.persistentNavKeyboard(lang));
                return;
            }

            Long listingId = parseLongOrNull(data.substring("OWNER:ARCHIVE:".length()));
            archiveOwnerListingById(chatId, listingId, lang);
            return;
        }

        if (data.startsWith("LANG:")) {
            if (!data.matches("LANG:(UA|RU|CZ|EN)")) {
                send(chatId, messageService.get(lang, "language.choose"), Keyboards.languageKeyboard());
                return;
            }
            String langCode = data.substring("LANG:".length());

            Language language = Language.valueOf(langCode);
            f.setLanguage(language);
            flowService.save(f);

            if (!f.isOnboarded()) {
                f.setOnboarded(true);
                flowService.save(f);

                searchCache.remove(userId);
                flowService.reset(userId);

                sendRegionsEntry(chatId, userId, msg(userId, "filter.start"));

            } else {
                send(chatId,
                        messageService.get(language, "language.updated"),
                        hasCompletedSearch(f) ? Keyboards.persistentNavKeyboard(language) : null);
                if (!hasCompletedSearch(f)) resumeSetup(chatId, userId, f, language);
            }
            return;
        }

        if (data.equals("ONBOARDING:START")) {
            if (f.isOnboarded()) {
                resumeSetup(chatId, userId, f, lang);
                return;
            }
            f.setOnboarded(true);
            flowService.save(f);

            searchCache.remove(userId);
            flowService.reset(userId);

            sendRegionsEntry(chatId, userId, msg(userId, "filter.start"));
            return;
        }

        if (data.startsWith("FAV:ADD:")) {
            String tokenValue = data.substring("FAV:ADD:".length());
            ListingDto dto = listingCacheService.get(tokenValue);

            if (dto == null) {
                answerCallback(callbackId, msg(userId, "favorites.expired"));
                return;
            }

            boolean added = favoriteService.addFavorite(userId, dto);

            if (added) {
                answerCallback(callbackId, msg(userId, "favorites.added"));
                if (favoriteService.countForUser(userId) >= 3) {
                    premiumOfferService.showIfEligible(f, PremiumOfferService.Trigger.FAVORITES);
                }
            } else {
                answerCallback(callbackId, msg(userId, "favorites.already.exists"));
            }
            return;
        }

        if (data.startsWith("FAV:REMOVE:")) {
            // Legacy keys were URL hashes and must never be treated as database IDs.
            if (!data.matches("FAV:REMOVE:ID:[1-9][0-9]{0,18}")) {
                send(chatId, msg(userId, "button.expired"), Keyboards.mainMenuKeyboard(lang));
                return;
            }
            try {
                long favoriteId = Long.parseLong(data.substring("FAV:REMOVE:ID:".length()));
                boolean removed = favoriteService.removeFavorite(userId, favoriteId);

                if (removed) {
                    send(chatId, msg(userId, "favorites.removed"), Keyboards.mainMenuKeyboard(lang));
                } else {
                    send(chatId, msg(userId, "favorites.already.removed"), Keyboards.mainMenuKeyboard(lang));
                }

            } catch (Exception e) {
                log.error("Favorite removal failed for user={}", userId, e);
                send(chatId, msg(userId, "favorites.remove.error"), Keyboards.mainMenuKeyboard(lang));
            }
            return;
        }

        if (data.startsWith("LISTING:")) {
            SearchPage page = searchCache.get(userId);
            if (page == null) {
                send(chatId, msg(userId, "search.results.saved.empty"), Keyboards.mainMenuKeyboard(lang));
                return;
            }
            int direction = data.equals("LISTING:NEXT:" + page.id()) ? 1
                    : data.equals("LISTING:PREV:" + page.id()) ? -1 : 0;
            int target = page.index() + direction;
            if (direction == 0 || target < 0 || target >= page.rows().size()) {
                send(chatId, msg(userId, "button.expired"), Keyboards.mainMenuKeyboard(lang));
                return;
            }
            if (page.premiumUntil() != null && !premiumService.isActive(f)) {
                searchCache.remove(userId);
                send(chatId, msg(userId, "button.expired"), Keyboards.mainMenuKeyboard(lang));
                return;
            }
            showPage(chatId, userId, page.rows(), target, direction, page, page.premiumUntil() == null ? null : f.getPremiumUntil());
            return;
        }

        if (data.startsWith("STOP_REASON:")) {
            if (searchStopFeedbackService.answer(userId, data)) {
                send(chatId, searchStopFeedbackService.thanks(lang), Keyboards.persistentNavKeyboard(lang));
            }
            return;
        }

        if (data.equals("STOP:CONFIRM") || data.equals("STOP:CANCEL")) {
            var pending = stopRequests.get(userId);
            if (pending == null || pending.chatId() != chatId
                    || pending.messageId() != update.getCallbackQuery().getMessage().getMessageId()) {
                send(chatId, msg(userId, "button.expired"), Keyboards.mainMenuKeyboard(lang));
                return;
            }
            stopRequests.remove(userId);
            if (data.equals("STOP:CANCEL")) {
                send(chatId, flowService.pretty(f, lang), Keyboards.filterActionsKeyboard(lang, resumeAction(f)));
                return;
            }
            if (!flowService.changeMainActivity(userId, false, pending.updatedAt())) {
                send(chatId, msg(userId, "button.expired"), Keyboards.mainMenuKeyboard(lang));
                return;
            }
            filterEditMode.remove(userId);
            UserFilter stopped = userFilterRepo.findFullById(userId).orElseThrow();
            send(chatId, msg(userId, "search.stopped") + "\n\n" + flowService.pretty(stopped, lang),
                    Keyboards.filterActionsKeyboard(lang, resumeAction(stopped)));
            askStopReason(chatId, userId, lang);
            return;
        }

        if (data.startsWith("MENU:")) {
            String action = data.substring("MENU:".length());

            switch (action) {
                case "NEW" -> {
                    filterEditMode.remove(userId);
                    showFreshListings(chatId, userId, lang, Keyboards.mainMenuKeyboard(lang),
                            "search.new.empty", "search.error");
                }

                case "FILTER" -> showSearches(chatId, f, lang);
                case "FAVORITES" -> showFavorites(chatId, userId);
                case "MORE" -> showMoreMenu(chatId, lang);
                case "ADD_LISTING" -> sendOwnerListingFormResult(chatId,
                        ownerListingFormHandler.start(userId, update.getCallbackQuery().getFrom().getUserName(), lang), lang);
                case "PREMIUM" -> showPremium(chatId, userId, f, lang);
                case "SERVICES" -> showServices(chatId, lang);
                case "LANGUAGE" -> send(chatId, messageService.get(lang, "language.choose"), Keyboards.languageKeyboard());
                case "SUPPORT" -> showSupport(chatId, userId, lang);

                case "STOP" -> {
                    filterEditMode.remove(userId);
                    if (!f.isActive()) {
                        send(chatId, msg(userId, "search.stopped.already"), Keyboards.mainMenuKeyboard(lang));
                        return;
                    }
                    promptStop(chatId, userId, f, lang);
                }

                default -> send(chatId, msg(userId, "menu.unknown.action"), Keyboards.mainMenuKeyboard(lang));
            }

            return;
        }

        if (data.startsWith("SERVICE:NO_AGENT")) {
            showPremium(chatId, userId, f, lang);
            return;
        }

        if (data.startsWith("SERVICE:OWNER_LISTING")) {
            sendOwnerListingFormResult(chatId, ownerListingFormHandler.start(userId, update.getCallbackQuery().getFrom().getUserName(), lang), lang);
            return;
        }

        if (data.equals("SERVICE:SUPPORT")) {
            showSupport(chatId, userId, lang);
            return;
        }

        if (data.equals("STATUS:VIEW")) {
            searchStatusMetricsService.record(userId, SearchStatusEvent.Type.VIEWED);
            UserFilter fullFilter = userFilterRepo.findFullById(userId).orElseGet(() -> f);
            send(chatId, flowService.pretty(fullFilter, lang), Keyboards.filterActionsKeyboard(lang, resumeAction(fullFilter)));
            return;
        }

        if (data.equals("STATUS:EDIT")) {
            searchStatusMetricsService.record(userId, SearchStatusEvent.Type.EDIT_OPENED);
            data = "EDIT:FILTER";
        }

        if (data.equals("SUPPORT:RAIFFEISEN")) {
            supportMetricsService.record(userId, SupportEvent.Type.RAIFFEISEN);
            send(chatId, raiffeisenSupportInfo(lang), Keyboards.supportKeyboard(lang));
            return;
        }

        if (data.equals("SUPPORT:PRIVATBANK")) {
            showSupportPayment(chatId, userId, lang, SupportEvent.Type.PRIVATBANK,
                    "PrivatBank", PaymentDestinations.PRIVATBANK);
            return;
        }

        if (data.equals("SUPPORT:PAYPAL")) {
            showSupportPayment(chatId, userId, lang, SupportEvent.Type.PAYPAL,
                    "PayPal", PaymentDestinations.PAYPAL);
            return;
        }

        if (data.equals("SUPPORT:REVOLUT")) {
            showSupportPayment(chatId, userId, lang, SupportEvent.Type.REVOLUT,
                    "Revolut", PaymentDestinations.REVOLUT);
            return;
        }

        if (data.equals("SUPPORT:BACK")) {
            send(chatId, switch (lang) {
                case RU -> "Другие полезные сервисы:";
                case CZ -> "Další užitečné služby:";
                case EN -> "Other useful services:";
                default -> "Інші корисні сервіси:";
            }, Keyboards.servicesInlineKeyboard(lang));
            return;
        }

        if (data.startsWith("SERVICE:DP_DOCUMENT")) {
            send(chatId, dpDocumentInfo(lang), Keyboards.dpDocumentKeyboard(lang));
            return;
        }

        if (data.startsWith("SERVICE:REAL_ESTATE")) {
            send(chatId, realEstateSearchInfo(lang), Keyboards.authorContactKeyboard(lang));
            return;
        }

        if (data.startsWith("REACTIVATE:RESUME") || data.startsWith("SEARCH:RESUME:")) {
            boolean reminder = data.startsWith("REACTIVATE:");
            if (!f.isOnboarded()) {
                sendWelcome(chatId);
                return;
            }
            if (f.getStep() != FlowStep.CONFIRM) {
                resumeSetup(chatId, userId, f, lang);
                return;
            }
            String expected = (reminder ? "REACTIVATE:" : "SEARCH:") + "RESUME:" + f.getUpdatedAt();
            if (f.isActive() || !data.equals(expected)) {
                send(chatId, flowService.pretty(f, lang), Keyboards.filterActionsKeyboard(lang, resumeAction(f)));
                return;
            }
            if (!flowService.changeMainActivity(userId, true, f.getUpdatedAt())) {
                send(chatId, msg(userId, "button.expired"), Keyboards.filterActionsKeyboard(lang));
                return;
            }
            filterEditMode.remove(userId);
            if (reminder) {
                reactivationMetricsService.record(userId, ReactivationEvent.Type.CLICKED);
                reactivationMetricsService.record(userId, ReactivationEvent.Type.ACTIVATED);
            }
            send(chatId, BroadcastMessages.reactivationActivatedText(lang), Keyboards.mainMenuKeyboard(lang));
            return;
        }

        if (data.equals("REACTIVATE:EDIT")) {
            reactivationMetricsService.record(userId, ReactivationEvent.Type.CLICKED);
            data = "EDIT:FILTER";
        }

        if (data.startsWith("EDIT:")) {
            String action = data.substring("EDIT:".length());
            UserFilter fullFilter = userFilterRepo.findFullById(userId)
                    .orElseGet(() -> f);

            switch (action) {
                case "FILTER" -> send(chatId,
                        flowService.pretty(fullFilter, lang),
                        Keyboards.editFilterKeyboard(hasDistricts(fullFilter), lang));

                case EDIT_CITY -> startMainEdit(chatId, userId, lang, fullFilter, FlowStep.CITY);
                case EDIT_DISTRICT -> {
                    if (hasDistricts(fullFilter)) startMainEdit(chatId, userId, lang, fullFilter, FlowStep.DISTRICT_GROUP);
                    else send(chatId, editUnavailable(lang), Keyboards.editFilterKeyboard(false, lang));
                }
                case EDIT_LAYOUT -> startMainEdit(chatId, userId, lang, fullFilter, FlowStep.LAYOUT);
                case "PRICE" -> startMainEdit(chatId, userId, lang, fullFilter, FlowStep.MAX_PRICE);
                default -> send(chatId, msg(userId, "callback.unknown") + data, null);
            }

            return;
        }

        if (data.startsWith("SETUP:BACK:")) {
            FlowStep previous = switch (f.getStep()) {
                case MAX_PRICE -> FlowStep.LAYOUT;
                case LAYOUT -> hasDistricts(f) ? FlowStep.DISTRICT_GROUP : FlowStep.CITY;
                case DISTRICT_GROUP -> FlowStep.CITY;
                default -> null;
            };
            if (previous == null || f.isActive() || !data.equals("SETUP:BACK:" + f.getStep())) {
                send(chatId, msg(userId, "button.expired"), Keyboards.mainMenuKeyboard(lang));
                return;
            }
            filterEditMode.remove(userId);
            f.setStep(previous);
            flowService.save(f);
            resumeSetup(chatId, userId, f, lang);
            return;
        }

        // Old wizard messages must not deactivate a completed subscription.
        if ((data.startsWith("REGION:") && f.getStep() != FlowStep.CITY)
                || (data.startsWith("GROUP:") && f.getStep() != FlowStep.DISTRICT_GROUP)
                || (data.startsWith("LAYOUT:") && (f.getStep() != FlowStep.LAYOUT || !data.matches("LAYOUT:(ROOM|[1-4])")))
                || (data.startsWith("PRICE:") && (f.getStep() != FlowStep.MAX_PRICE || f.getLayout() == null
                        || !data.matches("PRICE:(0|15000|18000|20000|25000|30000)")))
                || (data.equals("CONFIRM:SUBSCRIBE") && f.getStep() != FlowStep.CONFIRM)) {
            send(chatId, msg(userId, "button.expired"), Keyboards.mainMenuKeyboard(lang));
            return;
        }

        if (data.startsWith("REGION:")) {
            String code = data.substring("REGION:".length());

            if ("OTHER".equals(code)) {
                List<Region> otherRegions = regionRepo.findByPopularFalseOrderByTitleAsc();

                if (otherRegions == null || otherRegions.isEmpty()) {
                    send(chatId,
                            msg(userId, "city.unavailable"),
                            Keyboards.persistentNavKeyboard(lang));
                    return;
                }

                send(chatId,
                        switch (lang) {
                            case RU -> "Выберите город:";
                            case CZ -> "Vyberte město:";
                            case EN -> "Choose a city:";
                            default -> "Оберіть місто:";
                        },
                        Keyboards.regionsKeyboard(otherRegions)
                );

                return;
            }

            Region region = regionRepo.findByCode(code).orElse(null);
            if (region == null) {
                sendRegionsEntry(chatId, userId, msg(userId, "city.choose"));
                return;
            }

            f.setRegion(region);
            f.setRegionGroup(null);
            f.setLayout(null);
            f.setMaxPrice(null);
            f.setActive(false);

            if (region.isHasDistricts()) {
                f.setStep(FlowStep.DISTRICT_GROUP);
                flowService.save(f);

                List<RegionGroup> groups = regionGroupRepo.findByRegionId(region.getId());
                send(chatId, msg(userId, "district.choose"), Keyboards.regionGroupsKeyboard(groups, lang));
            } else {
                f.setStep(FlowStep.LAYOUT);
                flowService.save(f);

                send(chatId, msg(userId, "layout.choose"), Keyboards.layoutKeyboard(lang));
            }
            return;
        }

        if (data.startsWith("GROUP:")) {
            String groupCode = data.substring("GROUP:".length());

            RegionGroup group = regionGroupRepo.findByCode(groupCode).orElse(null);
            if (group == null || f.getRegion() == null || group.getRegion() == null
                    || !group.getRegion().getId().equals(f.getRegion().getId())) {
                resumeSetup(chatId, userId, f, lang);
                return;
            }

            f.setRegionGroup(group);
            f.setActive(false);

            f.setStep(FlowStep.LAYOUT);
            flowService.save(f);

            send(chatId, msg(userId, "layout.choose"), Keyboards.layoutKeyboard(lang));
            return;
        }

        if (data.startsWith("LAYOUT:")) {
            String layout = data.substring("LAYOUT:".length());

            f.setLayout(layout);
            f.setActive(false);

            f.setStep(FlowStep.MAX_PRICE);
            flowService.save(f);

            send(chatId, msg(userId, "price.choose"), Keyboards.priceKeyboard(lang));
            return;
        }

        if (data.startsWith("PRICE:")) {
            int price = Integer.parseInt(data.substring("PRICE:".length()));

            filterEditMode.remove(userId);
            f.setMaxPrice(price);
            f.setStep(FlowStep.CONFIRM);
            enableSubscriptionAndSendListings(chatId, userId, f, lang);

            return;
        }

        if (data.equals("CONFIRM:SUBSCRIBE") || data.startsWith("CONFIRM:STOP")) {
            // Legacy keyboards have no message or filter version binding.
            send(chatId, flowService.pretty(f, lang), Keyboards.filterActionsKeyboard(lang, resumeAction(f)));
            return;
        }

        if (data.equals("CONFIRM:RESET")) {
            startMainEdit(chatId, userId, lang, f, FlowStep.CITY);
            return;
        }

        if (data.startsWith("CONFIRM:SHOW")) {
            UserFilter fullFilter = userFilterRepo.findFullById(userId)
                    .orElseGet(() -> f);
            send(chatId, flowService.pretty(fullFilter, lang), Keyboards.filterActionsKeyboard(lang, resumeAction(fullFilter)));
            return;
        }

        send(chatId, msg(userId, "callback.unknown") + data, null);
    }

    private ReactivationResult sendReactivationMessages(int limit) {
        ReactivationResult result = new ReactivationResult();
        Instant now = Instant.now();
        Instant staleBefore = now.minus(java.time.Duration.ofDays(14));
        Instant canSendAgainBefore = now.minus(java.time.Duration.ofDays(30));

        List<UserFilter> candidates = userFilterRepo.findReactivationCandidates(
                staleBefore,
                canSendAgainBefore,
                PageRequest.of(0, limit)
        );

        result.checked = candidates.size();

        for (UserFilter user : candidates) {
            if (user.getTelegramUserId() == null) {
                result.skipped++;
                continue;
            }

            Language userLang = user.getLanguage() != null ? user.getLanguage() : Language.UA;

            try {
                send(user.getTelegramUserId(),
                        BroadcastMessages.reactivationText(flowService.pretty(user, userLang), userLang),
                        Keyboards.reactivationKeyboard(userLang));

                userFilterRepo.markReactivation(user.getTelegramUserId(), now);
                result.sent++;

            } catch (TelegramApiException e) {
                if (isUnreachableTelegramUser(e.getMessage())) {
                    userFilterRepo.disableUnreachableSearches(user.getTelegramUserId(), Instant.now());
                    result.deactivated++;
                } else {
                    result.failed++;
                    log.warn("Reactivation message failed for user={}", user.getTelegramUserId(), e);
                }
            } catch (Exception e) {
                result.failed++;
                log.error("Unexpected reactivation failure for user={}", user.getTelegramUserId(), e);
            }
        }

        return result;
    }

    private ReactivationResult sendInactiveReactivationMessages(int limit) {
        ReactivationResult result = new ReactivationResult();
        Instant now = Instant.now();
        Instant staleBefore = now.minus(java.time.Duration.ofDays(30));
        Instant canSendAgainBefore = now.minus(java.time.Duration.ofDays(90));

        List<UserFilter> candidates = userFilterRepo.findInactiveReactivationCandidates(
                now,
                staleBefore,
                canSendAgainBefore,
                PageRequest.of(0, limit)
        );
        result.checked = candidates.size();

        for (UserFilter user : candidates) {
            if (user.getTelegramUserId() == null) {
                result.skipped++;
                continue;
            }

            Language userLang = user.getLanguage() != null ? user.getLanguage() : Language.UA;
            try {
                send(user.getTelegramUserId(),
                        BroadcastMessages.inactiveReactivationText(flowService.pretty(user, userLang), userLang),
                        Keyboards.inactiveReactivationKeyboard(userLang, "REACTIVATE:RESUME:" + user.getUpdatedAt()));
                userFilterRepo.markInactiveReminder(user.getTelegramUserId(), now);
                reactivationMetricsService.record(user.getTelegramUserId(), ReactivationEvent.Type.SENT);
                result.sent++;
            } catch (TelegramApiException e) {
                if (isUnreachableTelegramUser(e.getMessage())) {
                    // Do not retry the same unreachable chat every evening. It is already inactive,
                    // so record the attempt and let the next batch continue with other users.
                    userFilterRepo.markInactiveReminder(user.getTelegramUserId(), now);
                    result.deactivated++;
                } else {
                    result.failed++;
                    log.warn("Inactive reactivation message failed user={} error={}", user.getTelegramUserId(), e.getMessage());
                }
            } catch (Exception e) {
                result.failed++;
                log.warn("Unexpected inactive reactivation failure user={}", user.getTelegramUserId(), e.getMessage());
            }
        }

        return result;
    }

    private ReactivationResult sendSearchStatusMessages(int limit) {
        ReactivationResult result = new ReactivationResult();
        Instant now = Instant.now();
        List<UserFilter> candidates = userFilterRepo.findSearchStatusCandidates(
                now, now.minus(java.time.Duration.ofDays(7)), now.minus(java.time.Duration.ofDays(4)),
                PageRequest.of(0, limit)
        );
        result.checked = candidates.size();

        for (UserFilter user : candidates) {
            Long targetUserId = user.getTelegramUserId();
            if (targetUserId == null) {
                result.skipped++;
                continue;
            }

            boolean premiumUser = user.getPremiumUntil() != null && user.getPremiumUntil().isAfter(now);
            int quietDays = premiumUser ? 4 : 7;
            Language userLang = user.getLanguage() != null ? user.getLanguage() : Language.UA;
            try {
                send(targetUserId,
                        BroadcastMessages.searchStatusText(flowService.pretty(user, userLang), premiumUser, quietDays, userLang),
                        Keyboards.searchStatusKeyboard(userLang));
                userFilterRepo.markSearchStatus(targetUserId, now);
                searchStatusMetricsService.record(targetUserId, SearchStatusEvent.Type.SENT);
                result.sent++;
            } catch (TelegramApiException e) {
                if (isUnreachableTelegramUser(e.getMessage())) {
                    userFilterRepo.disableUnreachableSearches(targetUserId, now);
                    result.deactivated++;
                } else {
                    result.failed++;
                    log.warn("Search status message failed user={} error={}", targetUserId, e.getMessage());
                }
            } catch (Exception e) {
                result.failed++;
                log.warn("Unexpected search status failure user={} error={}", targetUserId, e.getMessage());
            }
        }

        return result;
    }

    private ReactivationResult sendMilestone1500Messages(int limit) {
        ReactivationResult result = new ReactivationResult();
        Instant now = Instant.now();

        List<UserFilter> candidates = userFilterRepo.findMilestone1500Candidates(PageRequest.of(0, limit));
        result.checked = candidates.size();

        for (UserFilter user : candidates) {
            if (user.getTelegramUserId() == null) {
                result.skipped++;
                continue;
            }

            Language userLang = user.getLanguage() != null ? user.getLanguage() : Language.UA;

            try {
                send(user.getTelegramUserId(),
                        BroadcastMessages.milestone1500Text(userLang),
                        Keyboards.milestone1500Keyboard(userLang));

                userFilterRepo.markMilestone(user.getTelegramUserId(), now);
                result.sent++;

            } catch (TelegramApiException e) {
                if (isUnreachableTelegramUser(e.getMessage())) {
                    userFilterRepo.disableUnreachableSearches(user.getTelegramUserId(), Instant.now());
                    result.deactivated++;
                } else {
                    result.failed++;
                    log.warn("Milestone 1500 message failed for user={}", user.getTelegramUserId(), e);
                }
            } catch (Exception e) {
                result.failed++;
                log.error("Unexpected milestone 1500 failure for user={}", user.getTelegramUserId(), e);
            }
        }

        return result;
    }

    private void handleAdminCommand(long chatId, String text, Language lang) throws TelegramApiException {
        var keyboard = Keyboards.persistentNavKeyboard(lang);
        var command = AdminCommand.parse(text);
        if (command.isEmpty()) {
            send(chatId, "Перевірте назву команди та аргумент. ID або ліміт має бути одним додатним числом.", keyboard);
            return;
        }
        var request = command.get();
        switch (request.type()) {
            case ADMIN -> {
                var pages = searchCache.snapshot();
                int results = pages.stream().mapToInt(page -> page.rows().size()).sum();
                var report = adminStatistics.summary(pages.size(), results);
                send(chatId, report.text(), keyboard);
                send(chatId, adminStatistics.diagnostics(report.premiumCutoff()), null);
            }
            case HEALTH -> send(chatId, adminStatistics.healthStatusText(), keyboard);
            case PREMIUM_STATUS -> send(chatId, premiumStatusText(request.argument()), keyboard);
            case SENT -> send(chatId, sentListingsText(request.argument()), keyboard);
            case PREMIUM_PAYMENTS -> {
                var pending = premiumPaymentService.pendingRequests();
                send(chatId, premiumPaymentsText(pending, premiumPaymentService.recentRequests()), keyboard);
                for (PremiumPaymentRequest payment : pending) {
                    send(chatId, premiumPaymentRequestText(payment), Keyboards.premiumPaymentAdminKeyboard(payment.getId()));
                }
            }
            case OWNER_LIST -> sendOwnerListingsList(chatId, request.limit());
            case OWNER_VIEW -> showOwnerListingById(chatId, request.argument(), lang);
            case OWNER_ARCHIVE -> archiveOwnerListingById(chatId, request.argument(), lang);
            case REACTIVATE_INACTIVE -> send(chatId, sendInactiveReactivationMessages(request.limit())
                    .summary("🔄 Inactive-user reactivation finished", "Skipped"), keyboard);
            case SEARCH_STATUS -> send(chatId, sendSearchStatusMessages(request.limit())
                    .summary("🔎 Search status messages finished", "Skipped (recent listing)"), keyboard);
            case REACTIVATE -> send(chatId, sendReactivationMessages(request.limit())
                    .summary("🔄 Reactivation finished", "Skipped"), keyboard);
            case MILESTONE1500 -> send(chatId, sendMilestone1500Messages(request.limit())
                    .summary("🎉 Milestone 1500 finished", "Skipped"), keyboard);
        }
    }

    private String sentListingsText(Long telegramUserId) {
        long total = sentLogRepo.countByTelegramUserIdAndPendingUntilIsNull(telegramUserId);
        var recent = sentLogRepo.findTop8ByTelegramUserIdAndPendingUntilIsNullOrderBySentAtDesc(telegramUserId);
        if (recent.isEmpty()) {
            return "📬 Надіслані оголошення\n\nДля користувача " + telegramUserId + " ще немає записів.";
        }

        StringBuilder result = new StringBuilder("📬 Останні надіслані оголошення\n\n")
                .append("Telegram ID: ").append(telegramUserId)
                .append("\nУсього в журналі: ").append(total)
                .append("\nПоказано останні: ").append(recent.size());

        for (var sent : recent) {
            result.append("\n\n🕒 ").append(formatInstant(sent.getSentAt()))
                    .append("\n").append(sent.getListingKey());
        }
        return result.toString();
    }

    private String premiumStatusText(Long telegramUserId) {
        UserFilter user = userFilterRepo.findFullById(telegramUserId).orElse(null);
        if (user == null) {
            return "❌ Користувача " + telegramUserId + " не знайдено.";
        }

        PremiumSearch search = premiumService.findSearch(telegramUserId).orElse(null);
        boolean premiumActive = premiumService.isActive(user);
        boolean secondSearchActive = search != null && search.isActive();
        boolean schedulerEligible = user.isActive() || (premiumActive && secondSearchActive);

        String mainSearch = "🏠 Основний пошук\n"
                + "Активний: " + yesNo(user.isActive())
                + "\nОнбординг: " + yesNo(user.isOnboarded())
                + "\nКрок: " + user.getStep()
                + "\nМісто: " + regionTitle(user.getRegion())
                + "\nРайон: " + regionGroupTitle(user.getRegionGroup())
                + "\nТип: " + valueOrDash(user.getLayout())
                + "\nБюджет: " + priceText(user.getMaxPrice());

        String premiumSearch = search == null
                ? "💎 Другий Premium-пошук\nНе створений"
                : "💎 Другий Premium-пошук\n"
                        + "Активний: " + yesNo(search.isActive())
                        + "\nМісто: " + regionTitle(search.getRegion())
                        + "\nРайон: " + regionGroupTitle(search.getRegionGroup())
                        + "\nТип: " + valueOrDash(search.getLayout())
                        + "\nБюджет: " + priceText(search.getMaxPrice());

        return "🔎 Premium status\n\n"
                + "Telegram ID: " + telegramUserId
                + "\nPremium активний: " + yesNo(premiumActive)
                + "\nДіє до: " + (user.getPremiumUntil() == null ? "—" : user.getPremiumUntil())
                + "\nПотрапить у наступний цикл: " + yesNo(schedulerEligible)
                + "\n\n" + mainSearch + "\n\n" + premiumSearch;
    }

    private String premiumPaymentsText(List<PremiumPaymentRequest> pending, List<PremiumPaymentRequest> recent) {
        StringBuilder text = new StringBuilder("💳 Premium payments\n\nОчікують перевірки: ")
                .append(pending.size());
        if (pending.isEmpty()) {
            text.append("\nНемає заявок, що очікують на підтвердження.");
        }
        text.append("\n\nОстанні операції:");
        recent.stream().limit(10).forEach(request -> text.append("\n#")
                .append(request.getId()).append(" · ")
                .append(request.getStatus()).append(" · ")
                .append(request.getTelegramUserId()).append(" · ")
                .append(premiumViewService.paymentMethodTitle(request.getPaymentMethod())).append(" · ")
                .append(formatInstant(request.getCreatedAt())));
        text.append("\n\n⭐ Telegram Stars");
        starPayments.recent().forEach(order -> text.append("\n")
                .append(order.getTelegramUserId()).append(" · ").append(order.getStars()).append(" ⭐ · ")
                .append(formatInstant(order.getPaidAt())).append(" · ").append(order.getPayload()));
        return text.toString();
    }

    private void reportPaymentDecision(long chatId, long requestId, long recipient, boolean approved,
                                       Language lang) throws TelegramApiException {
        String result = "VS " + requestId + " · " + recipient
                + (approved ? " · ✅ Додано 30 днів Premium" : " · ❌ Заявку відхилено");
        try {
            Language target = getUserLanguage(recipient);
            if (approved) send(recipient, premiumViewService.activated(target), Keyboards.premiumActiveKeyboard(target));
            else send(recipient, premiumViewService.rejected(target), Keyboards.persistentNavKeyboard(target));
        } catch (TelegramApiException | RuntimeException e) {
            log.warn("Payment decision saved, notification unconfirmed request={} error={}", requestId, e.getClass().getSimpleName());
            result += "\n⚠️ Не вдалося підтвердити надсилання повідомлення користувачу.";
        }
        send(chatId, result, Keyboards.persistentNavKeyboard(lang));
    }

    private String premiumPaymentRequestText(PremiumPaymentRequest request) {
        return "💎 Заявка на Premium #" + request.getId()
                + "\nКористувач: " + request.getTelegramUserId()
                + "\nСпосіб: " + premiumViewService.paymentMethodTitle(request.getPaymentMethod())
                + "\nСума: " + request.getAmountCzk() + " Kč / 30 днів"
                + "\nСтворено: " + formatInstant(request.getCreatedAt());
    }

    private String premiumExpiryReminderText(Language lang, Instant premiumUntil) {
        String expires = formatInstant(premiumUntil);
        return switch (lang) {
            case RU -> "💎 Premium действует до " + expires + ".\n\nПродлите доступ, чтобы сохранить второй поиск, приоритетную обработку, до 10 уведомлений за цикл и проверенные предложения от владельцев первыми.";
            case CZ -> "💎 Premium platí do " + expires + ".\n\nProdloužením si zachováte druhé hledání, prioritní zpracování, až 10 upozornění za cyklus a ověřené nabídky od majitelů jako první.";
            case EN -> "💎 Premium is active until " + expires + ".\n\nRenew to keep your second search, priority processing, up to 10 alerts per cycle, and verified owner listings first.";
            default -> "💎 Premium діє до " + expires + ".\n\nПродовжте доступ, щоб зберегти другий пошук, пріоритетну обробку, до 10 сповіщень за цикл та перевірені пропозиції від власників першими.";
        };
    }

    private String premiumSecondSearchReminderText(Language lang) {
        return switch (lang) {
            case RU -> "💎 Ваш Premium уже активен. Настройте второй независимый поиск — например, для другого района, планировки или бюджета. Так вы получите главную возможность Premium.";
            case CZ -> "💎 Váš Premium už je aktivní. Nastavte si druhé nezávislé hledání — například pro jinou lokalitu, dispozici nebo rozpočet. Získáte tak hlavní výhodu Premium.";
            case EN -> "💎 Your Premium is already active. Set up your second independent search—for another area, layout, or budget—to use the main Premium benefit.";
            default -> "💎 Ваш Premium уже активний. Налаштуйте другий незалежний пошук — наприклад, для іншого району, планування або бюджету. Так ви отримаєте головну можливість Premium.";
        };
    }

    private String yesNo(boolean value) {
        return value ? "✅ так" : "❌ ні";
    }

    private String regionTitle(Region region) {
        return region == null ? "—" : valueOrDash(region.getTitle());
    }

    private String regionGroupTitle(RegionGroup regionGroup) {
        return regionGroup == null ? "—" : valueOrDash(regionGroup.getTitle());
    }

    private String priceText(Integer price) {
        return price == null || price == 0 ? "без ліміту" : price + " Kč";
    }

    private String valueOrDash(String value) {
        return value == null || value.isBlank() ? "—" : value;
    }

    private Long parseLongOrNull(String value) {
        try {
            return Long.parseLong(value);
        } catch (Exception e) {
            return null;
        }
    }

    private boolean isUnreachableTelegramUser(String message) {
        if (message == null) {
            return false;
        }

        String lower = message.toLowerCase();
        return lower.contains("bot was blocked by the user")
                || lower.contains("user is deactivated")
                || lower.contains("chat not found");
    }

    private boolean hasCompletedSearch(UserFilter filter) {
        return filter.isActive() || filter.getStep() == FlowStep.CONFIRM;
    }

    private void enableSubscriptionAndSendListings(long chatId, long userId, UserFilter filter, Language lang) throws TelegramApiException {
        filter.setActive(true);
        flowService.save(filter);
        showSavedMainSearch(chatId, userId, lang);
    }

    private void showSavedMainSearch(long chatId, long userId, Language lang) throws TelegramApiException {
        UserFilter fullFilter = userFilterRepo.findFullById(userId).orElseThrow();

        send(chatId,
                msg(userId, "subscribe.enabled") + "\n\n" + flowService.pretty(fullFilter, lang),
                Keyboards.persistentNavKeyboard(lang));

        showFreshListings(chatId, userId, lang, Keyboards.mainMenuKeyboard(lang),
                "search.new.empty", "notify.fetch.failed");
    }

    private void showFreshListings(long chatId, long userId, Language lang, ReplyKeyboard keyboard,
                                   String emptyKey, String errorKey) throws TelegramApiException {
        try {
            var results = findFreshListings(userId);
            var listings = results.rows();
            if (listings.isEmpty()) {
                send(chatId, messageService.get(lang, emptyKey), keyboard);
                return;
            }

            String summary = messageService.get(lang, "search.found.prefix") + listings.size()
                    + messageService.get(lang, "search.found.middle") + 1
                    + messageService.get(lang, "search.found.suffix");
            send(chatId, summary, keyboard);
            startPagedSearch(chatId, userId, results);
        } catch (Exception e) {
            log.error("Manual listing check failed for user={} errorKey={}", userId, errorKey, e);
            send(chatId, messageService.get(lang, errorKey), keyboard);
        }
    }

    private ParserService.ManualResults findFreshListings(long userId) throws java.io.IOException {
        searchCache.remove(userId);
        return parserService.findNewListings(userId);
    }

    private void startPagedSearch(long chatId, long userId, ParserService.ManualResults results) throws TelegramApiException {
        showPage(chatId, userId, results.rows(), 0, 1, null, results.premiumUntil());
    }

    private void resumeSetup(long chatId, long userId, UserFilter f, Language lang) throws TelegramApiException {
        switch (f.getStep()) {
            case DISTRICT_GROUP -> {
                if (f.getRegion() == null) {
                    f.setStep(FlowStep.CITY);
                    flowService.save(f);
                    sendRegionsEntry(chatId, userId, msg(userId, "city.choose"));
                    return;
                }
                var groups = regionGroupRepo.findByRegionId(f.getRegion().getId());
                send(chatId, msg(userId, "district.choose"), Keyboards.regionGroupsKeyboard(groups, lang));
            }
            case LAYOUT -> send(chatId, msg(userId, "layout.choose"), Keyboards.layoutKeyboard(lang));
            case MAX_PRICE -> send(chatId, msg(userId, "price.choose"), Keyboards.priceKeyboard(lang));
            case CITY -> sendRegionsEntry(chatId, userId, msg(userId, "city.choose"));
            case CONFIRM -> send(chatId, msg(userId, "menu.title"), Keyboards.persistentNavKeyboard(lang));
        }
    }

    private boolean hasDistricts(UserFilter filter) {
        return filter != null && filter.getRegion() != null && filter.getRegion().isHasDistricts();
    }

    private String editPrompt(Language lang, String target) {
        return switch (target) {
            case EDIT_CITY -> switch (lang) {
                case RU -> "Выберите новый город:";
                case CZ -> "Vyberte nové mesto:";
                case EN -> "Choose a new city:";
                default -> "Оберіть нове місто:";
            };
            default -> switch (lang) {
                case RU -> "Выберите новое значение:";
                case CZ -> "Vyberte novou hodnotu:";
                case EN -> "Choose a new value:";
                default -> "Оберіть нове значення:";
            };
        };
    }

    private String editUnavailable(Language lang) {
        return switch (lang) {
            case RU -> "У этого города нет выбора районов. Можно изменить город, тип квартиры или цену.";
            case CZ -> "Toto město nemá výběr oblastí. Můžete změnit město, typ bytu nebo cenu.";
            case EN -> "This city has no district selector. You can change city, apartment type, or price.";
            default -> "У цьому місті немає вибору районів. Можна змінити місто, тип квартири або ціну.";
        };
    }

    private String raiffeisenSupportInfo(Language lang) {
        return switch (lang) {
            case RU -> """
                    💳 Raiffeisenbank

                    Счёт: %s

                    Откройте приложение своего банка, выберите платёж по реквизитам и укажите этот счёт.""".formatted(PaymentDestinations.RAIFFEISEN);
            case CZ -> """
                    💳 Raiffeisenbank

                    Účet: %s

                    Otevřete aplikaci své banky, zvolte platbu na účet a zadejte tento účet.""".formatted(PaymentDestinations.RAIFFEISEN);
            case EN -> """
                    💳 Raiffeisenbank

                    Account: %s

                    Open your banking app, choose a bank transfer and enter this account.""".formatted(PaymentDestinations.RAIFFEISEN);
            default -> """
                    💳 Raiffeisenbank

                    Рахунок: %s

                    Відкрийте застосунок свого банку, оберіть платіж за реквізитами та вкажіть цей рахунок.""".formatted(PaymentDestinations.RAIFFEISEN);
        };
    }

    private void showSupport(long chatId, long userId, Language lang) throws TelegramApiException {
        supportMetricsService.record(userId, SupportEvent.Type.OPENED);
        send(chatId, supportText(lang), Keyboards.supportKeyboard(lang));
    }

    private void showSupportPayment(long chatId,
                                    long userId,
                                    Language lang,
                                    SupportEvent.Type type,
                                    String paymentMethod,
                                    String url) throws TelegramApiException {
        supportMetricsService.record(userId, type);
        String text = switch (lang) {
            case RU -> "Спасибо за поддержку 💙\n\nМожно выбрать сумму 50, 100 или 200 Kč — любая помощь приближает месячную цель.";
            case CZ -> "Děkujeme za podporu 💙\n\nMůžete zvolit částku 50, 100 nebo 200 Kč — každá pomoc přibližuje měsíční cíl.";
            case EN -> "Thank you for your support 💙\n\nYou can choose 50, 100, or 200 Kč — every contribution helps reach the monthly goal.";
            default -> "Дякуємо за підтримку 💙\n\nМожна обрати 50, 100 або 200 Kč — кожна допомога наближає місячну ціль.";
        };
        send(chatId, text, Keyboards.supportPaymentKeyboard(paymentMethod, url, lang));
    }

    private String supportText(Language lang) {
        return switch (lang) {
            case RU -> """
                    Спасибо, что пользуетесь ботом 💙

                    Если бот экономит вам время на поиске, помогите ему оставаться бесплатным.

                    Цель на сервер, парсеры и развитие: %d Kč в месяц. Даже 50 Kč имеют значение.

                    Самый простой способ — Raiffeisen. Другие варианты ниже:""".formatted(supportMonthlyGoalCzk);
            case CZ -> """
                    Děkujeme, že používáte bota 💙

                    Pokud vám bot šetří čas při hledání, pomozte mu zůstat zdarma.

                    Cíl na server, parsery a vývoj: %d Kč měsíčně. I 50 Kč pomůže.

                    Nejjednodušší možnost je Raiffeisen. Další možnosti jsou níže:""".formatted(supportMonthlyGoalCzk);
            case EN -> """
                    Thank you for using the bot 💙

                    If the bot saves you time in your search, help keep it free.

                    The monthly goal for the server, parsers, and development is %d Kč. Even 50 Kč helps.

                    The simplest option is Raiffeisen. Other options are below:""".formatted(supportMonthlyGoalCzk);
            default -> """
                    Дякую, що користуєтеся ботом 💙

                    Якщо бот заощаджує ваш час на пошуку, допоможіть йому залишатися безкоштовним.

                    Ціль на сервер, парсери та розвиток: %d Kč на місяць. Навіть 50 Kč мають значення.

                    Найпростіший спосіб — Raiffeisen. Інші варіанти нижче:""".formatted(supportMonthlyGoalCzk);
        };
    }

    private String dpDocumentInfo(Language lang) {
        return switch (lang) {
            case RU -> """
🇺🇦 Запись в ДП Документ Прага

Неофициальный канал, где отслеживают электронную очередь и доступные места для записи в центре ДП «Документ» в Праге и других городах.

Проверяйте информацию самостоятельно — бот только делится полезным источником.
""";
            case CZ -> """
🇺🇦 Rezervace DP Dokument Praha

Neoficiální kanál, kde sledují elektronickou frontu a volná místa pro rezervaci v centru DP „Dokument“ v Praze a dalších městech.

Informace si prosím ověřujte sami — bot pouze sdílí užitečný zdroj.
""";
            case EN -> """
🇺🇦 DP Document Prague appointments

An unofficial channel that tracks the electronic queue and available appointment slots at the DP Document center in Prague and other cities.

Please verify the information yourself — the bot only shares a useful source.
""";
            default -> """
🇺🇦 Запис у ДП Документ Прага

Неофіційний канал, де відстежують електронну чергу та доступні місця для запису в центрі ДП «Документ» у Празі та інших містах.

Перевіряйте інформацію самостійно — бот лише ділиться корисним джерелом.
""";
        };
    }

    private String resumeAction(UserFilter user) {
        return !user.isActive() && user.getStep() == FlowStep.CONFIRM ? "SEARCH:RESUME:" + user.getUpdatedAt() : null;
    }

    private void promptStop(long chatId, long userId, UserFilter user, Language lang) throws TelegramApiException {
        String text = switch (lang) {
            case RU -> "Остановить основной поиск? Отдельный Premium-поиск продолжит работать, если настроен.";
            case CZ -> "Zastavit hlavní hledání? Pokud máte nastavené druhé Premium hledání, zůstane aktivní.";
            case EN -> "Stop the main search? A separate Premium search will stay active if configured.";
            default -> "Зупинити основний пошук? Окремий Premium-пошук продовжить працювати, якщо налаштований.";
        };
        var sent = telegramClient.execute(SendMessage.builder().chatId(chatId).text(text)
                .replyMarkup(Keyboards.stopConfirmationKeyboard(lang)).build());
        stopRequests.put(userId, new StopRequest(chatId, sent.getMessageId(), user.getUpdatedAt()));
    }

    private void startMainEdit(long chatId, long userId, Language lang, UserFilter current, FlowStep step)
            throws TelegramApiException {
        if (current == null || current.getRegion() == null || !hasCompletedSearch(current)) step = FlowStep.CITY;
        if (step == FlowStep.CITY) {
            promptMainEdit(chatId, userId, lang, step, null, null, null, null);
            return;
        }
        if (step == FlowStep.MAX_PRICE && (current.getLayout() == null || current.getLayout().isBlank())) {
            step = FlowStep.LAYOUT;
        }
        // Only a direct district/layout edit can reuse an existing budget, including zero.
        Integer quickPrice = step == FlowStep.MAX_PRICE ? null : current.getMaxPrice();
        promptMainEdit(chatId, userId, lang, step, current.getRegion(), current.getRegionGroup(),
                current.getLayout(), quickPrice);
    }

    private void promptMainEdit(long chatId, long userId, Language lang, FlowStep step, Region region,
                                RegionGroup group, String layout, Integer quickPrice) throws TelegramApiException {
        String text;
        InlineKeyboardMarkup choices;
        switch (step) {
            case CITY -> {
                text = editPrompt(lang, EDIT_CITY);
                choices = Keyboards.regionsEntryKeyboard(regionRepo.findByPopularTrueOrderByTitleAsc(), lang);
            }
            case DISTRICT_GROUP -> {
                text = msg(userId, "district.choose");
                choices = Keyboards.regionGroupsKeyboard(regionGroupRepo.findByRegionId(region.getId()), lang);
            }
            case LAYOUT -> {
                text = msg(userId, "layout.choose");
                choices = Keyboards.layoutKeyboard(lang);
            }
            case MAX_PRICE -> {
                text = msg(userId, "price.choose");
                choices = Keyboards.priceKeyboard(lang);
            }
            default -> throw new IllegalArgumentException("Invalid edit step");
        }
        promptDraft(filterEditMode, chatId, userId, text, Keyboards.mainSearchEdit(choices, lang),
                region, group, layout, quickPrice);
    }

    private void editMainSearch(long chatId, long userId, int messageId, String data, UserFilter user, Language lang)
            throws TelegramApiException {
        var draft = filterEditMode.get(userId);
        if (draft == null || draft.chatId() != chatId || draft.messageId() != messageId || !draft.choices().contains(data)) {
            send(chatId, msg(userId, "button.expired"), Keyboards.mainMenuKeyboard(lang));
            return;
        }
        if (data.equals("MAIN:CANCEL")) {
            filterEditMode.remove(userId);
            if (hasCompletedSearch(user)) send(chatId, flowService.pretty(user, lang), Keyboards.filterActionsKeyboard(lang, resumeAction(user)));
            else resumeSetup(chatId, userId, user, lang);
            return;
        }
        Region region = draft.region();
        RegionGroup group = draft.group();
        String layout = draft.layout();
        Integer price = draft.quickPrice();
        String value = data.substring(data.lastIndexOf(':') + 1);
        if (data.startsWith("MAIN:SETUP:BACK:")) {
            FlowStep previous = switch (FlowStep.valueOf(value)) {
                case MAX_PRICE -> FlowStep.LAYOUT;
                case LAYOUT -> region.isHasDistricts() ? FlowStep.DISTRICT_GROUP : FlowStep.CITY;
                default -> FlowStep.CITY;
            };
            promptMainEdit(chatId, userId, lang, previous, region, group, null, null);
            return;
        }
        if (data.equals("MAIN:REGION:OTHER")) {
            var others = regionRepo.findByPopularFalseOrderByTitleAsc();
            if (others.isEmpty()) {
                promptMainEdit(chatId, userId, lang, FlowStep.CITY, null, null, null, null);
                return;
            }
            promptDraft(filterEditMode, chatId, userId, msg(userId, "city.choose"),
                    Keyboards.mainSearchEdit(Keyboards.regionsKeyboard(others), lang), null, null, null, null);
            return;
        }
        if (data.startsWith("MAIN:REGION:")) {
            region = regionRepo.findByCode(value).orElseThrow();
            promptMainEdit(chatId, userId, lang, region.isHasDistricts() ? FlowStep.DISTRICT_GROUP : FlowStep.LAYOUT,
                    region, null, null, null);
            return;
        }
        if (data.startsWith("MAIN:GROUP:")) {
            group = regionGroupRepo.findByCode(value).orElseThrow();
            if (!region.getId().equals(group.getRegion().getId())) return;
            if (layout == null || layout.isBlank() || price == null) {
                promptMainEdit(chatId, userId, lang, FlowStep.LAYOUT, region, group, null, null);
                return;
            }
        } else if (data.startsWith("MAIN:LAYOUT:")) {
            layout = value;
            if (price == null) {
                promptMainEdit(chatId, userId, lang, FlowStep.MAX_PRICE, region, group, layout, null);
                return;
            }
        } else if (data.startsWith("MAIN:PRICE:")) {
            price = Integer.parseInt(value);
        } else return;

        flowService.completeMainSearch(userId, region, group, layout, price);
        filterEditMode.remove(userId);
        searchCache.remove(userId);
        showSavedMainSearch(chatId, userId, lang);
    }

    private void promptSecondSearch(long chatId, long userId, Language lang, String text, InlineKeyboardMarkup keyboard,
                                    Region region, RegionGroup group, String layout) throws TelegramApiException {
        promptDraft(searchDrafts, chatId, userId, text, Keyboards.withSearchCancel(keyboard, lang),
                region, group, layout, null);
    }

    private void promptDraft(InteractionCache<SearchDraft> cache, long chatId, long userId, String text,
                             InlineKeyboardMarkup markup, Region region, RegionGroup group, String layout,
                             Integer quickPrice) throws TelegramApiException {
        var choices = markup.getKeyboard().stream().flatMap(List::stream).map(button -> button.getCallbackData()).toList();
        var message = telegramClient.execute(SendMessage.builder().chatId(chatId).text(text).replyMarkup(markup).build());
        // Keep the previous step usable if Telegram failed to deliver the next one.
        cache.put(userId, new SearchDraft(chatId, message.getMessageId(), choices, region, group, layout, quickPrice));
    }

    private void editSecondSearch(long chatId, long userId, int messageId, String data, UserFilter user, Language lang)
            throws TelegramApiException {
        var draft = searchDrafts.get(userId);
        if (draft == null || draft.chatId() != chatId || draft.messageId() != messageId || !draft.choices().contains(data)) {
            send(chatId, msg(userId, "button.expired"), Keyboards.mainMenuKeyboard(lang));
            return;
        }
        if (data.equals("PREMIUM:CANCEL_EDIT")) {
            searchDrafts.remove(userId);
            showSearches(chatId, user, lang);
            return;
        }
        if (!premiumService.isActive(user)) {
            searchDrafts.remove(userId);
            sendPremiumIntro(chatId, userId, lang);
            return;
        }
        String value = data.substring(data.lastIndexOf(':') + 1);
        if (data.startsWith("PREMIUM:REGION:")) {
            Region region = regionRepo.findByCode(value).orElseThrow();
            List<RegionGroup> groups = region.isHasDistricts() ? regionGroupRepo.findByRegionId(region.getId()) : List.of();
            if (groups.isEmpty()) {
                promptSecondSearch(chatId, userId, lang, premiumViewService.chooseLayout(lang),
                        Keyboards.premiumLayoutKeyboard(lang), region, null, null);
            } else {
                promptSecondSearch(chatId, userId, lang, premiumViewService.chooseDistrict(lang),
                        Keyboards.premiumRegionGroupsKeyboard(groups), region, null, null);
            }
        } else if (data.startsWith("PREMIUM:GROUP:")) {
            var group = regionGroupRepo.findByCode(value).orElseThrow();
            if (!draft.region().getId().equals(group.getRegion().getId())) return;
            promptSecondSearch(chatId, userId, lang, premiumViewService.chooseLayout(lang),
                    Keyboards.premiumLayoutKeyboard(lang), draft.region(), group, null);
        } else if (data.startsWith("PREMIUM:LAYOUT:")) {
            promptSecondSearch(chatId, userId, lang, premiumViewService.choosePrice(lang),
                    Keyboards.premiumPriceKeyboard(lang), draft.region(), draft.group(), value);
        } else if (data.startsWith("PREMIUM:PRICE:")) {
            var saved = premiumService.saveCompletedSearch(userId, draft.region(), draft.group(),
                    draft.layout(), Integer.parseInt(value));
            searchDrafts.remove(userId);
            if (saved.isEmpty()) {
                sendPremiumIntro(chatId, userId, lang);
                return;
            }
            searchCache.remove(userId);
            send(chatId, premiumViewService.searchReady(lang, saved.get()), Keyboards.premiumSearchActionsKeyboard(lang));
        }
    }

    private List<String> transferMethods() {
        return adminId > 0 && transfers != null ? transfers.methods() : List.of();
    }

    private void handlePaymentChoice(long chat, String data, Language lang) throws TelegramApiException {
        var methods = transferMethods();
        if (data.startsWith("BANK:PAID:")) {
            Long id = parseLongOrNull(data.substring("BANK:PAID:".length()));
            var request = id == null || methods.isEmpty() ? null : premiumPaymentService.submit(chat, id).orElse(null);
            if (request == null) {
                send(chat, premiumPaymentService.pending(chat) ? PremiumTransfers.pending(lang) : premiumViewService.paymentSupport(lang), null);
                return;
            }
            premiumMetricsService.record(chat, PremiumEvent.Type.REQUEST_SUBMITTED);
            try {
                send(adminId, premiumPaymentRequestText(request), Keyboards.premiumPaymentAdminKeyboard(id));
            } catch (TelegramApiException e) {
                log.warn("Premium request {} saved but admin notification failed", id);
            }
            send(chat, PremiumTransfers.pending(lang) + " · VS " + id, null);
            return;
        }
        if (premiumPaymentService.pending(chat)) {
            send(chat, PremiumTransfers.pending(lang), null);
            return;
        }
        if (data.startsWith("BANK:METHOD:")) {
            String method = data.substring("BANK:METHOD:".length());
            if (methods.contains(method)) {
                premiumMetricsService.record(chat, PremiumEvent.Type.valueOf("BANK_" + method));
                var request = premiumPaymentService.open(chat, method).orElse(null);
                if (request == null) {
                    send(chat, PremiumTransfers.pending(lang), null);
                    return;
                }
                send(chat, premiumViewService.paymentMethodTitle(method) + transfers.instructions(lang, method, request.getId()),
                        Keyboards.transferActions(lang, request.getId()));
                premiumMetricsService.record(chat, PremiumEvent.Type.PAYMENT_METHOD_SELECTED);
                return;
            }
        }
        String title = switch (lang) {
            case UA -> "Оплата Premium на 30 днів";
            case RU -> "Оплата Premium на 30 дней";
            case CZ -> "Platba za Premium na 30 dní";
            case EN -> "Payment for 30 days of Premium";
        };
        send(chat, "💎 " + title, Keyboards.paymentChoices(methods, premiumViewService));
    }

    private void sendPremiumIntro(long chatId, long userId, Language lang) throws TelegramApiException {
        if (premiumPaymentService != null && premiumPaymentService.pending(userId)) {
            send(chatId, PremiumTransfers.pending(lang), null);
            return;
        }
        telegramClient.execute(SendMessage.builder()
                .chatId(chatId)
                .text(premiumViewService.paymentIntro(lang))
                .parseMode("HTML")
                .replyMarkup(Keyboards.premiumPaymentMethodsKeyboard(lang, transferMethods(), premiumViewService))
                .build());
        premiumMetricsService.record(userId, PremiumEvent.Type.OPENED);
    }

    private void showPremium(long chatId, long userId, UserFilter user, Language lang) throws TelegramApiException {
        if (premiumService.isActive(user)) {
            send(chatId, premiumViewService.overview(lang, user.getPremiumUntil()), Keyboards.premiumOverviewKeyboard(lang));
        } else {
            sendPremiumIntro(chatId, userId, lang);
        }
    }

    private void askStopReason(long chatId, long userId, Language lang) {
        try {
            Long id = searchStopFeedbackService.create(userId);
            send(chatId, searchStopFeedbackService.question(lang), searchStopFeedbackService.keyboard(id, lang));
        } catch (Exception e) {
            log.warn("Search stop feedback prompt failed user={} errorType={}", userId, e.getClass().getSimpleName());
        }
    }

    private void showSearches(long chatId, UserFilter user, Language lang) throws TelegramApiException {
        if (!premiumService.isActive(user)) {
            send(chatId, flowService.pretty(user, lang) + "\n\n" + premiumViewService.secondSearchHint(lang),
                    Keyboards.freeSearchActionsKeyboard(lang, resumeAction(user)));
            premiumMetricsService.record(user.getTelegramUserId(), PremiumEvent.Type.SECOND_SEARCH_OFFER_SHOWN);
            return;
        }

        PremiumSearch secondSearch = premiumService.findActiveSearch(user.getTelegramUserId()).orElse(null);
        String mainLabel = switch (lang) {
            case RU -> "1️⃣ Основной поиск";
            case CZ -> "1️⃣ Hlavní hledání";
            case EN -> "1️⃣ Main search";
            default -> "1️⃣ Основний пошук";
        };
        String premiumLabel = switch (lang) {
            case RU -> "2️⃣ Premium-поиск";
            case CZ -> "2️⃣ Premium hledání";
            case EN -> "2️⃣ Premium search";
            default -> "2️⃣ Premium-пошук";
        };
        String secondDetails = secondSearch == null
                ? premiumViewService.searchNotConfigured(lang)
                : premiumViewService.searchReady(lang, secondSearch);

        send(chatId,
                "📋 " + switch (lang) {
                    case RU -> "Мои поиски";
                    case CZ -> "Moje hledání";
                    case EN -> "My searches";
                    default -> "Мої пошуки";
                } + "\n\n" + mainLabel + "\n" + flowService.pretty(user, lang)
                        + "\n\n" + premiumLabel + "\n" + secondDetails,
                Keyboards.searchesKeyboard(secondSearch != null, lang));
    }

    private Integer parsePrice(String value) {
        try {
            int price = Integer.parseInt(value);
            return price >= 0 && price <= 100_000 ? price : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String realEstateSearchInfo(Language lang) {
        return switch (lang) {
            case RU -> """
🏘 Поиск недвижимости

Сервис в разработке.

План: поиск квартир, домов и других объектов недвижимости в Чехии в одном месте. Если хотите предложить идею или первыми протестировать сервис, напишите автору.
""";
            case CZ -> """
🏘 Hledání nemovitostí

Služba je ve vývoji.

Plán: hledání bytů, domů a dalších nemovitostí v Česku na jednom místě. Pokud máte nápad nebo chcete službu vyzkoušet mezi prvními, napište autorovi.
""";
            case EN -> """
🏘 Real estate search

This service is in development.

Plan: search apartments, houses, and other real estate in Czechia in one place. If you have an idea or want to test it early, contact the author.
""";
            default -> """
🏘 Пошук нерухомості

Сервіс у розробці.

План: пошук квартир, будинків та інших об'єктів нерухомості в Чехії в одному місці. Якщо маєте ідею або хочете протестувати сервіс першими, напишіть автору.
""";
        };
    }

    private boolean availableInManualSearch(ListingDto listing) {
        String link = listing.link();
        if (link != null && link.startsWith("owner:")) {
            return approvedOwner(link.substring("owner:".length())) != null;
        }
        return notificationService.isAvailableForDelivery(listing);
    }

    private void showPage(long chatId, long userId, List<ListingDto> rows, int index,
                          int direction, SearchPage previous, Instant premiumUntil) throws TelegramApiException {
        var listings = new java.util.ArrayList<>(rows);
        while (!listings.isEmpty() && !availableInManualSearch(listings.get(index))) {
            listings.remove(index);
            if (direction < 0) index--;
            index = Math.max(0, Math.min(index, listings.size() - 1));
        }
        if (listings.isEmpty()) {
            searchCache.remove(userId);
            send(chatId, msg(userId, "search.results.saved.empty"), Keyboards.mainMenuKeyboard(getUserLanguage(userId)));
            return;
        }
        // Availability checks may outlast the remaining subscription.
        if (premiumUntil != null && !premiumUntil.isAfter(Instant.now())) {
            searchCache.remove(userId);
            send(chatId, msg(userId, "button.expired"), Keyboards.mainMenuKeyboard(getUserLanguage(userId)));
            return;
        }
        String id = java.util.UUID.randomUUID().toString();
        // Keep the previous buttons usable when sending the replacement card fails.
        sendListingCard(chatId, userId, listings.get(index), index, listings.size(), id);
        SearchPage next = new SearchPage(List.copyOf(listings), index, id, premiumUntil);
        if (previous == null) searchCache.put(userId, next);
        else searchCache.replaceIfCurrent(userId, previous, next);
    }

    private void showFavorites(long chatId, long userId) throws TelegramApiException {
        List<FavoriteListing> favorites = favoriteService.getFavorites(userId);
        Language lang = getUserLanguage(userId);

        if (favorites.isEmpty()) {
            send(chatId, msg(userId, "favorites.empty"), Keyboards.mainMenuKeyboard(lang));
            return;
        }

        send(chatId, msg(userId, "favorites.title"), Keyboards.mainMenuKeyboard(lang));

        for (FavoriteListing fav : favorites) {
            sendFavorite(chatId, userId, fav);
        }
    }

    private void disableInlineKeyboard(Update update) {
        try {
            var msg = update.getCallbackQuery().getMessage();

            telegramClient.execute(
                    EditMessageReplyMarkup.builder()
                            .chatId(msg.getChatId())
                            .messageId(msg.getMessageId())
                            .replyMarkup(null)
                            .build()
            );

        } catch (Exception ignored) {
        }
    }

    private void answerCallback(String callbackQueryId) {
        try {
            telegramClient.execute(
                    AnswerCallbackQuery.builder()
                            .callbackQueryId(callbackQueryId)
                            .build()
            );
        } catch (TelegramApiException e) {
            if (!isExpiredCallback(e)) {
                log.warn("AnswerCallbackQuery failed", e);
            }
        }
    }

    private void answerCallback(String callbackQueryId, String text) {
        try {
            telegramClient.execute(
                    AnswerCallbackQuery.builder()
                            .callbackQueryId(callbackQueryId)
                            .text(text)
                            .showAlert(false)
                            .build()
            );
        } catch (TelegramApiException e) {
            if (!isExpiredCallback(e)) {
                log.warn("AnswerCallbackQuery with text failed", e);
            }
        }
    }

    private boolean isExpiredCallback(TelegramApiException e) {
        String message = e.getMessage();
        return message != null
                && message.contains("query is too old and response timeout expired");
    }

    private void sendRegionsEntry(long chatId, long userId, String text) throws TelegramApiException {
        Language lang = getUserLanguage(userId);
        List<Region> popularRegions = regionRepo.findByPopularTrueOrderByTitleAsc();

        if (popularRegions == null || popularRegions.isEmpty()) {
            send(chatId,
                    msg(userId, "city.unavailable"),
                    Keyboards.persistentNavKeyboard(lang));
            return;
        }

        send(chatId, text, Keyboards.regionsEntryKeyboard(popularRegions, lang));
    }

    private void send(long chatId, String text, ReplyKeyboard keyboard) throws TelegramApiException {
        SendMessage.SendMessageBuilder b = SendMessage.builder()
                .chatId(chatId)
                .text(text);

        if (keyboard != null) {
            b.replyMarkup(keyboard);
        }

        telegramClient.execute(b.build());
    }

    private void sendWelcome(long chatId) throws TelegramApiException {
        String prompt = messageService.get(Language.UA, "language.choose");
        var keyboard = Keyboards.languageKeyboard();
        try (InputStream image = getClass().getResourceAsStream("/images/winter-prague-banner.png")) {
            if (image != null) {
                telegramClient.execute(SendPhoto.builder()
                        .chatId(chatId)
                        .photo(new InputFile(image, "winter-prague-banner.png"))
                        .caption(prompt)
                        .replyMarkup(keyboard)
                        .build());
                return;
            }
            log.warn("Winter banner resource is missing");
        } catch (Exception e) {
            log.warn("Could not send winter banner", e);
        }
        send(chatId, prompt, keyboard);
    }

    private void sendFavorite(long chatId, long userId, FavoriteListing fav) throws TelegramApiException {
        Language lang = getUserLanguage(userId);

        boolean internal = fav.getLink().startsWith("owner:");
        OwnerListing owner = internal ? approvedOwner(fav.getLink().substring("owner:".length())) : null;
        String title = internal ? (owner == null ? unavailableOwner(lang) : owner.getTitle()) : fav.getTitle();
        ListingCard card = ListingCard.format(title, fav.getPriceCzk(), fav.getLocality(),
                displaySource(fav.getSource(), lang), "", "", "", lang, owner == null ? null : owner.getContact());

        String link = fav.getLink();

        if (hasUsablePhotoUrl(fav.getPhotoUrl())) {
            try {
                telegramClient.execute(
                        SendPhoto.builder()
                                .chatId(chatId)
                                .photo(new InputFile(fav.getPhotoUrl()))
                                .caption(card.text())
                                .captionEntities(card.entities())
                                .replyMarkup(Keyboards.favoriteKeyboard(fav.getId(), link, lang))
                                .build()
                );
                return;
            } catch (Exception e) {
                log.warn("Favorite photo send failed, falling back to text: link={}", fav.getLink(), e);
            }
        }

        telegramClient.execute(
                SendMessage.builder()
                        .chatId(chatId)
                        .text(card.text())
                        .entities(card.entities())
                        .replyMarkup(Keyboards.favoriteKeyboard(fav.getId(), link, lang))
                        .build()
        );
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

    private String trimCaption(String text) {
        if (text == null) {
            return "";
        }

        return text.length() <= 1024 ? text : text.substring(0, 1020) + "...";
    }

    private Language getUserLanguage(long userId) {
        try {
            return userFilterRepo.findById(userId)
                    .map(UserFilter::getLanguage)
                    .orElse(Language.UA);
        } catch (Exception e) {
            return Language.UA;
        }
    }

    private String msg(long userId, String key) {
        return messageService.get(getUserLanguage(userId), key);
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

    @Scheduled(fixedDelayString = "${rentbot.cache.cleanup-delay-ms:3600000}")
    void cleanupExpiredInteractionCaches() {
        searchCache.cleanup();
        filterEditMode.cleanup();
        searchDrafts.cleanup();
        stopRequests.cleanup();
    }

    private void sendListingCard(long chatId, long userId, ListingDto l, int index, int total, String pageId) throws TelegramApiException {
        Language lang = getUserLanguage(userId);

        ListingCard card = ListingCard.format(l.title(), l.priceCzk(), l.locality(),
                displaySource(l.source(), lang), formatTimeAgo(l.foundAt(), lang), "",
                listingLabel(lang) + " " + (index + 1) + " / " + total, lang, l.ownerContact());

        String tokenValue = listingCacheService.put(l);
        String link = l.link();

        if (hasUsablePhotoUrl(l.photoUrl())) {
            try {
                telegramClient.execute(
                        SendPhoto.builder()
                                .chatId(chatId)
                                .photo(new InputFile(l.photoUrl()))
                                .caption(card.text())
                                .captionEntities(card.entities())
                                .replyMarkup(Keyboards.listingPagerKeyboard(tokenValue, link, lang, pageId, index, total))
                                .build()
                );
                return;
            } catch (Exception e) {
                log.warn("Paged listing photo send failed, falling back to text: link={}", l.link(), e);
            }
        }

        telegramClient.execute(
                SendMessage.builder()
                        .chatId(chatId)
                        .text(card.text())
                        .entities(card.entities())
                        .replyMarkup(Keyboards.listingPagerKeyboard(tokenValue, link, lang, pageId, index, total))
                        .build()
        );
    }

    private String formatTimeAgo(LocalDateTime time, Language lang) {
        if (time == null) {
            return "—";
        }

        java.time.Duration diff = java.time.Duration.between(time, LocalDateTime.now());

        long minutes = diff.toMinutes();
        long hours = diff.toHours();
        long days = diff.toDays();

        if (minutes < 60) {
            return switch (lang) {
                case RU -> "только что";
                case CZ -> "právě teď";
                case EN -> "just now";
                default -> "щойно";
            };
        }

        if (hours < 24) {
            return switch (lang) {
                case RU -> hours + " ч назад";
                case CZ -> "před " + hours + " h";
                case EN -> hours + "h ago";
                default -> hours + " год тому";
            };
        }

        if (days == 1) {
            return switch (lang) {
                case RU -> "вчера";
                case CZ -> "včera";
                case EN -> "yesterday";
                default -> "вчора";
            };
        }

        if (days == 2) {
            return switch (lang) {
                case RU -> "позавчера";
                case CZ -> "předevčírem";
                case EN -> "the day before yesterday";
                default -> "позавчора";
            };
        }

        if (days < 7) {
            return switch (lang) {
                case RU -> days + " дн. назад";
                case CZ -> "před " + days + " dny";
                case EN -> days + " days ago";
                default -> days + " днів тому";
            };
        }

        return time.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM"));
    }

    private String listingLabel(Language lang) {
        return switch (lang) {
            case RU -> "Объявление";
            case CZ -> "Inzerát";
            case EN -> "Listing";
            default -> "Оголошення";
        };
    }

    private static class ReactivationResult {
        private int checked;
        private int sent;
        private int skipped;
        private int deactivated;
        private int failed;

        String summary(String title, String skippedLabel) {
            return """
                    %s

                    Candidates checked: %d
                    Sent: %d
                    %s: %d
                    Deactivated: %d
                    Failed: %d
                    """.formatted(title, checked, sent, skippedLabel, skipped, deactivated, failed);
        }
    }

}
