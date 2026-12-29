package com.yourapp.rentbot.service;

import com.yourapp.rentbot.flow.FlowStep;
import com.yourapp.rentbot.i18n.Language;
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
        long users = userFilterRepo.count();
        long active = userFilterRepo.countByActiveTrue();
        long inactive = users - active;
        long ukrainianUsers = userFilterRepo.countByLanguage(Language.UA);
        long russianUsers = userFilterRepo.countByLanguage(Language.RU);
        long czechUsers = userFilterRepo.countByLanguage(Language.CZ);
        long englishUsers = userFilterRepo.countByLanguage(Language.EN);

        long onboarded = userFilterRepo.countByOnboardedTrue();
        long notOnboarded = userFilterRepo.countByOnboardedFalse();

        long layoutChosen = userFilterRepo.countByLayoutIsNotNull();
        long priceChosen = userFilterRepo.countByMaxPriceIsNotNull();

        long layoutRoom = userFilterRepo.countByLayout("ROOM");
        long layout1 = userFilterRepo.countByLayout("1");
        long layout2 = userFilterRepo.countByLayout("2");
        long layout3 = userFilterRepo.countByLayout("3");
        long layout4 = userFilterRepo.countByLayout("4");

        Double avgMaxPriceValue = userFilterRepo.findAverageMaxPrice();
        long avgMaxPrice = avgMaxPriceValue != null ? Math.round(avgMaxPriceValue) : 0;

        long cityStep = userFilterRepo.countByStep(FlowStep.CITY);
        long districtStep = userFilterRepo.countByStep(FlowStep.DISTRICT_GROUP);
        long layoutStep = userFilterRepo.countByStep(FlowStep.LAYOUT);
        long priceStep = userFilterRepo.countByStep(FlowStep.MAX_PRICE);
        long confirmActiveStep = userFilterRepo.countByStepAndActiveTrue(FlowStep.CONFIRM);
        long confirmStep = userFilterRepo.countByStep(FlowStep.CONFIRM) - confirmActiveStep;
        long doneStep = confirmActiveStep;

        long favorites = favoriteService.countAll();
        long approvedOwnerListings = ownerListingService.countApprovedListings();
        Instant now = Instant.now();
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

        long updated24h = userFilterRepo.countByUpdatedAtAfter(now.minus(java.time.Duration.ofHours(24)));
        long updated7d = userFilterRepo.countByUpdatedAtAfter(now.minus(java.time.Duration.ofDays(7)));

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
                        inactive,
                        onboarded,
                        onboardingConversion,
                        notOnboarded,
                        ukrainianUsers,
                        russianUsers,
                        czechUsers,
                        englishUsers,
                        layoutChosen,
                        priceChosen,
                        avgMaxPrice,
                        layoutRoom,
                        layout1,
                        layout2,
                        layout3,
                        layout4,
                        cityStep,
                        districtStep,
                        layoutStep,
                        priceStep,
                        confirmStep,
                        doneStep,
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
                        updated24h,
                        updated7d,
                        activeConversion,
                        cachedSearchUsers,
                        cachedSearchResults,

                        AdminStatisticsMessages.parsingStats(runStats, schedulerStats)
                );

        return new Summary(stats, premiumCutoff);
    }

    public String diagnostics(Instant premiumCutoff) {
        String starsReport = premiumMetricsService.starsReport(premiumCutoff, starPayments.paidSince(premiumCutoff));
        return String.join("\n\n", starsReport, premiumMetricsService.diagnostics(),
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
