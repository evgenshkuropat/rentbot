package com.yourapp.rentbot.service;

import com.yourapp.rentbot.repo.UserFilterRepo;
import com.yourapp.rentbot.service.dto.ParserRunStats;
import com.yourapp.rentbot.service.dto.SchedulerRunStats;
import org.springframework.stereotype.Service;

import java.time.Instant;

import static com.yourapp.rentbot.service.AdminStatisticsMessages.formatInstant;

@Service
public class AdminStatisticsService {
    public record Summary(String text, Instant premiumCutoff) {}

    private final UserFilterRepo userFilterRepo;
    private final FavoriteService favoriteService;
    private final OwnerListingService ownerListingService;
    private final NotificationService notificationService;
    private final SupportMetricsService supportMetricsService;
    private final ReactivationMetricsService reactivationMetricsService;
    private final SearchStatusMetricsService searchStatusMetricsService;
    private final PremiumMetricsService premiumMetricsService;
    private final ParserService parserService;
    private final SchedulerService schedulerService;
    private final StarPaymentService starPayments;
    private final SearchStopFeedbackService searchStopFeedbackService;

    public AdminStatisticsService(
            UserFilterRepo userFilterRepo,
            FavoriteService favoriteService,
            OwnerListingService ownerListingService,
            NotificationService notificationService,
            SupportMetricsService supportMetricsService,
            ReactivationMetricsService reactivationMetricsService,
            SearchStatusMetricsService searchStatusMetricsService,
            PremiumMetricsService premiumMetricsService,
            ParserService parserService,
            SchedulerService schedulerService,
            StarPaymentService starPayments,
            SearchStopFeedbackService searchStopFeedbackService) {
        this.userFilterRepo = userFilterRepo;
        this.favoriteService = favoriteService;
        this.ownerListingService = ownerListingService;
        this.notificationService = notificationService;
        this.supportMetricsService = supportMetricsService;
        this.reactivationMetricsService = reactivationMetricsService;
        this.searchStatusMetricsService = searchStatusMetricsService;
        this.premiumMetricsService = premiumMetricsService;
        this.parserService = parserService;
        this.schedulerService = schedulerService;
        this.starPayments = starPayments;
        this.searchStopFeedbackService = searchStopFeedbackService;
    }

    public Summary summary(int cachedSearchUsers, int cachedSearchResults) {
        Instant now = Instant.now();
        var counts = userFilterRepo.userStats(now.minus(java.time.Duration.ofHours(24)),
                now.minus(java.time.Duration.ofDays(7)));
        long users = counts.getUsers();
        long active = counts.getActive();
        long onboarded = counts.getOnboarded();
        Double average = counts.getAveragePrice();
        long avgMaxPrice = average == null ? 0 : Math.round(average);

        long favorites = favoriteService.countAll();
        long approvedOwnerListings = ownerListingService.countApprovedListings();
        long sentLast14Days = notificationService.countSentSince(
                now.minus(java.time.Duration.ofDays(14))
        );
        SupportMetricsService.SupportMetrics supportMetrics = supportMetricsService.since(
                now.minus(java.time.Duration.ofDays(14))
        );
        ReactivationMetricsService.ReactivationMetrics reactivationMetrics = reactivationMetricsService.since(
                now.minus(java.time.Duration.ofDays(30))
        );
        SearchStatusMetricsService.SearchStatusMetrics searchStatusMetrics = searchStatusMetricsService.since(
                now.minus(java.time.Duration.ofDays(14))
        );
        Instant premiumCutoff = now.minus(java.time.Duration.ofDays(30));
        PremiumMetricsService.PremiumMetrics premiumMetrics = premiumMetricsService.since(
                premiumCutoff,
                now,
                now.plus(java.time.Duration.ofDays(7))
        );

        ParserRunStats runStats = parserService.getLastRunStats();
        SchedulerRunStats schedulerStats = schedulerService.getLastRunStats();

        long onboardingConversion = users > 0 ? Math.round((onboarded * 100.0) / users) : 0;
        long activeConversion = users > 0 ? Math.round((active * 100.0) / users) : 0;

        String stats = """
📊 Статистика бота

👤 Усього користувачів: %d
✅ Активних підписок: %d
⛔ Неактивних: %d

🚀 Пройшли онбординг: %d (%d%%)
😴 Не пройшли онбординг: %d

🌐 Мова інтерфейсу:
🇺🇦 Українська: %d
🇷🇺 Русский: %d
🇨🇿 Čeština: %d
🇬🇧 English: %d

🛏 Обрали тип квартири: %d
💰 Обрали max price: %d
💵 Середній max price: %d Kč

🚪 Кімната: %d
🏠 1 кімната: %d
🏠 2 кімнати: %d
🏠 3 кімнати: %d
🏠 4+ кімнати: %d

🧭 STEP CITY: %d
🧭 STEP DISTRICT_GROUP: %d
🧭 STEP LAYOUT: %d
🧭 STEP MAX_PRICE: %d
🧭 STEP CONFIRM (неактивні): %d
🧭 CONFIRM + активна підписка: %d

⭐ Усього в обраному: %d
🏡 Унікальних активних оголошень власників: %d
📩 Успішно надіслано за останні 14 днів: %d

💙 Підтримка за 14 днів:
Відкрили екран: %d (%d користувачів)
Обрали спосіб: Raiffeisen %d · PrivatBank %d · PayPal %d · Revolut %d

🔄 Повернення неактивних за 30 днів:
Надіслано: %d (%d користувачів)
Натиснули: %d (%d користувачів)
Відновили пошук: %d (%d користувачів)

🔎 Статус пошуку за 14 днів:
Надіслано: %d (%d користувачів)
Переглянули пошук: %d (%d користувачів)
Відкрили зміну параметрів: %d (%d користувачів)

💎 Premium за 30 днів
Екран Premium — %d користувачів · Контекстна пропозиція — %d користувачів / натиснули — %d
Другий пошук — надіслано екран: %d (%d користувачів) · натиснули: %d (%d користувачів)
Обрали оплату: %d · Ручні заявки: %d
Підтверджено: %d · Відхилено: %d
Активний зараз: %d · Закінчується за 7 днів: %d · Другий пошук налаштовано: %d

🕒 Збережено фільтри за 24 год: %d
📆 Збережено фільтри за 7 днів: %d

📈 Конверсія в активну підписку: %d%%

🗂 Користувачів у searchCache: %d
📦 Оголошень у searchCache: %d

%s
"""
                .formatted(
                        users,
                        active,
                        users - active,
                        onboarded,
                        onboardingConversion,
                        users - onboarded,
                        counts.getUkrainianUsers(),
                        counts.getRussianUsers(),
                        counts.getCzechUsers(),
                        counts.getEnglishUsers(),
                        counts.getLayoutChosen(),
                        counts.getPriceChosen(),
                        avgMaxPrice,
                        counts.getLayoutRoom(),
                        counts.getLayout1(),
                        counts.getLayout2(),
                        counts.getLayout3(),
                        counts.getLayout4(),
                        counts.getCityStep(),
                        counts.getDistrictStep(),
                        counts.getLayoutStep(),
                        counts.getPriceStep(),
                        counts.getConfirmStep() - counts.getConfirmActiveStep(),
                        counts.getConfirmActiveStep(),
                        favorites,
                        approvedOwnerListings,
                        sentLast14Days,
                        supportMetrics.opened(),
                        supportMetrics.uniqueOpenedUsers(),
                        supportMetrics.raiffeisen(),
                        supportMetrics.privatBank(),
                        supportMetrics.paypal(),
                        supportMetrics.revolut(),
                        reactivationMetrics.sent(),
                        reactivationMetrics.uniqueSentUsers(),
                        reactivationMetrics.clicked(),
                        reactivationMetrics.uniqueClickedUsers(),
                        reactivationMetrics.activated(),
                        reactivationMetrics.uniqueActivatedUsers(),
                        searchStatusMetrics.sent(),
                        searchStatusMetrics.uniqueSentUsers(),
                        searchStatusMetrics.viewed(),
                        searchStatusMetrics.uniqueViewedUsers(),
                        searchStatusMetrics.editOpened(),
                        searchStatusMetrics.uniqueEditOpenedUsers(),
                        premiumMetrics.opened(),
                        premiumMetrics.contextualOfferShown(),
                        premiumMetrics.contextualOfferClicked(),
                        premiumMetrics.secondSearchOfferShown(),
                        premiumMetrics.secondSearchOfferShownUsers(),
                        premiumMetrics.secondSearchOfferClicked(),
                        premiumMetrics.secondSearchOfferClickedUsers(),
                        premiumMetrics.paymentMethodSelected(),
                        premiumMetrics.requestSubmitted(),
                        premiumMetrics.approved(),
                        premiumMetrics.rejected(),
                        premiumMetrics.activeNow(),
                        premiumMetrics.expiringWithin7Days(),
                        premiumMetrics.secondSearchConfigured(),
                        counts.getUpdated24h(),
                        counts.getUpdated7d(),
                        activeConversion,
                        cachedSearchUsers,
                        cachedSearchResults,

                        AdminStatisticsMessages.parsingStats(runStats, schedulerStats)
                );

        return new Summary(stats, premiumCutoff);
    }

    public String diagnostics(Instant premiumCutoff) {
        String starsReport = premiumMetricsService.starsReport(premiumCutoff, starPayments.paidSince(premiumCutoff));
        return String.join("\n\n", starsReport, premiumMetricsService.engagementReport(premiumCutoff),
                notificationService.sentSourceReport(Instant.now()), premiumMetricsService.diagnostics(),
                deliveryOutcomeStats(), searchStopFeedbackService.adminStats());
    }

    private String deliveryOutcomeStats() {
        var outcomes = schedulerService.getLastDeliveryOutcomes();
        return "Результати перевірок останнього циклу:"
                + "\nВже надсилали або зарезервовано: " + outcomes.getOrDefault(NotificationService.DeliveryOutcome.ALREADY_SENT, 0)
                + "\nНедоступні або статус не підтверджено: " + outcomes.getOrDefault(NotificationService.DeliveryOutcome.UNAVAILABLE, 0)
                + "\nНеактивний пошук: " + outcomes.getOrDefault(NotificationService.DeliveryOutcome.INACTIVE_USER, 0)
                + "\nНекоректне посилання: " + outcomes.getOrDefault(NotificationService.DeliveryOutcome.INVALID_LINK, 0)
                + "\nБот заблокований: " + outcomes.getOrDefault(NotificationService.DeliveryOutcome.BLOCKED, 0)
                + "\nВідкладено через ліміт Telegram: " + outcomes.getOrDefault(NotificationService.DeliveryOutcome.RATE_LIMITED, 0)
                + "\nРезультат надсилання невідомий: " + outcomes.getOrDefault(NotificationService.DeliveryOutcome.UNCERTAIN, 0)
                + "\nНадіслано без підтвердження в БД: " + outcomes.getOrDefault(NotificationService.DeliveryOutcome.SENT_UNRECORDED, 0)
                + "\nПомилка надсилання або запису результату: " + outcomes.getOrDefault(NotificationService.DeliveryOutcome.FAILED, 0);
    }

    private static String timingSeconds(long millis) {
        return millis < 0 ? "—" : String.format(java.util.Locale.ROOT, "%.1f с", millis / 1000.0);
    }

    public String healthStatusText() {
        SchedulerRunStats scheduler = schedulerService.getLastRunStats();
        ParserRunStats parser = parserService.getLastRunStats();
        Instant completedAt = schedulerService.getLastCompletedAt();
        boolean recent = completedAt != null
                && java.time.Duration.between(completedAt, Instant.now()).toMinutes() < 20;
        boolean hasResults = scheduler.aggregateFilteredBase() > 0 && scheduler.aggregateFinal() > 0;
        Instant failureAt = schedulerService.getLastFailureAt();
        int pending = notificationService.pendingConfirmations();
        String status = recent && hasResults && failureAt == null && pending == 0 ? "✅ Норма" : "⚠️ Потребує перевірки";

        return "🩺 Стан бота: " + status
                + "\nОстанній повний цикл: " + formatInstant(completedAt)
                + (failureAt == null ? "" : "\n⚠️ Цикл перервано: " + formatInstant(failureAt))
                + "\nОчікують запису в БД після надсилання: " + pending
                + "\n\n👥 Оброблено: " + scheduler.usersProcessed()
                + "\n🔎 Зі співпадіннями: " + scheduler.usersWithMatches()
                + "\n📤 Нових надіслано: " + scheduler.totalSent()
                + "\n📦 У фінальній видачі: " + scheduler.aggregateFinal()
                + "\n🧪 До diversify: " + scheduler.aggregateFilteredBase()
                + "\n\n⏱ Тривалість циклу: " + timingSeconds(scheduler.timing().cycleMs())
                + "\nПідготовка Bazoš: " + timingSeconds(scheduler.timing().bazosWarmupMs())
                + "\nЗбір за регіонами: " + timingSeconds(scheduler.timing().regionsMs())
                + "\nВід початку циклу до першого надсилання: " + timingSeconds(scheduler.timing().firstSentMs())
                + "\nВід збору регіону до надсилання (середнє / макс.): "
                + timingSeconds(scheduler.timing().averageReadyToSentMs()) + " / "
                + timingSeconds(scheduler.timing().maxReadyToSentMs())
                + "\n\n📡 Останній парсинг:"
                + "\nSreality: " + parser.srealityRaw()
                + "\niDNES: " + parser.idnesRaw()
                + "\nBezrealitky: " + parser.bezrealitkyRaw()
                + "\nBazoš: " + parser.bazosRaw()
                + "\nDigiReality owners: " + parser.digirealityRaw()
                + "\nRealFree: " + parser.realfreeRaw();
    }
}
