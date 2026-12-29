package com.yourapp.rentbot.service;

import com.yourapp.rentbot.service.NotificationService.DeliveryOutcome;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.meta.generics.TelegramClient;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

@Component
public class BotHealthMonitor {
    private static final Logger log = LoggerFactory.getLogger(BotHealthMonitor.class);
    private final SchedulerService scheduler;
    private final ParserService parser;
    private final TelegramClient telegramClient;
    private final long adminId;
    private final int stalledAfterMinutes;
    private final int maxCycleDurationMinutes;
    private Instant lastObservedCycle;
    private final Instant startedAt = Instant.now();
    private int consecutiveEmptyCycles;
    private final Set<String> activeAlerts = new HashSet<>();
    private final Map<String, Integer> missing = new HashMap<>();
    private final Set<String> observedSources = new HashSet<>();
    private SchedulerService.Incident reportedIncident;
    private double baselinePerRegion;
    private int lowCycles;

    public BotHealthMonitor(SchedulerService scheduler,
                            ParserService parser,
                            TelegramClient telegramClient,
                            @Value("${TELEGRAM_ADMIN_ID}") long adminId,
                            @Value("${rentbot.health.stalled-after-minutes:40}") int stalledAfterMinutes,
                            @Value("${rentbot.health.max-cycle-duration-minutes:60}") int maxCycleDurationMinutes) {
        this.scheduler = scheduler;
        this.parser = parser;
        this.telegramClient = telegramClient;
        this.adminId = adminId;
        this.stalledAfterMinutes = Math.max(20, stalledAfterMinutes);
        this.maxCycleDurationMinutes = Math.max(this.stalledAfterMinutes, maxCycleDurationMinutes);
    }

    @Scheduled(fixedDelayString = "${rentbot.health.check-delay-ms:300000}", initialDelayString = "${rentbot.health.initial-delay-ms:300000}")
    public void check() {
        checkAt(Instant.now());
    }

    void checkAt(Instant now) {
        var cycle = scheduler.completedCycle();
        Instant completedAt = cycle.completedAt();
        checkIncident(scheduler.lastIncident(), completedAt);

        Instant start = scheduler.getStartedAt();
        boolean running = scheduler.isRunning() && start != null;
        Instant reference = running ? start : completedAt == null ? startedAt : completedAt;
        int limit = running ? maxCycleDurationMinutes : stalledAfterMinutes;
        boolean stalled = Duration.between(reference, now).toMinutes() >= limit;
        if (stalled) {
            alertOnce("stalled", "⚠️ Контроль бота. " + (running ? "Поточний цикл триває " :
                    "Немає завершеного циклу вже ") + limit + " хв або більше. Перевір Railway logs.");
        }
        if (completedAt == null) return;
        // A new attempt alone does not demonstrate recovery.
        boolean fresh = !completedAt.equals(lastObservedCycle);
        if (!stalled && Duration.between(completedAt, now).toMinutes() < stalledAfterMinutes) {
            resolve("stalled", "✅ Розсилка знову завершує повні цикли.");
        }
        if (fresh) lastObservedCycle = completedAt;
        var stats = cycle.stats();
        if (stats.usersProcessed() == 0) {
            consecutiveEmptyCycles = lowCycles = 0;
            baselinePerRegion = 0;
            missing.clear();
            return;
        }

        boolean empty = stats.aggregateFilteredBase() == 0 || stats.aggregateFinal() == 0;
        if (fresh) consecutiveEmptyCycles = empty ? consecutiveEmptyCycles + 1 : 0;
        if (consecutiveEmptyCycles >= 2) {
            alertOnce("empty", "⚠️ Два повних цикли поспіль без результатів. Перевір парсери та фільтри.");
        } else if (!empty) {
            resolve("empty", "✅ Результати пошуку знову надходять.");
        }

        var outcomes = cycle.outcomes();
        int errors = outcomes.getOrDefault(DeliveryOutcome.FAILED, 0)
                + outcomes.getOrDefault(DeliveryOutcome.UNCERTAIN, 0)
                + outcomes.getOrDefault(DeliveryOutcome.RATE_LIMITED, 0);
        if (errors >= 3 && stats.totalSent() == 0) {
            alertOnce("delivery", "⚠️ Жодної успішної відправки за цикл. Помилки, невизначені або відкладені спроби: " + errors);
        } else if (stats.totalSent() > 0) {
            resolve("delivery", "✅ Telegram знову приймає оголошення.");
        }

        // Count regional results before user filters. A quiet cycle with no new flats is normal.
        var sources = cycle.regional();
        if (stats.parserRuns() < 5 || sources.total() == 0) {
            missing.clear();
            lowCycles = 0;
            return;
        }
        source("Sreality", sources.sreality(), true, fresh);
        source("Bezrealitky", sources.bezrealitky(), true, fresh);
        source("Bazoš", sources.bazos(), true, fresh);
        if (parser.isIdnesEnabled()) source("iDNES", sources.idnes(), true, fresh);
        source("RealFree", sources.realfree(), false, fresh);
        source("DigiReality", sources.digireality(), false, fresh);

        double perRegion = (double) sources.total() / stats.parserRuns();
        if (fresh) {
            if (perRegion < baselinePerRegion * 0.3) lowCycles++;
            else {
                lowCycles = 0;
                baselinePerRegion = perRegion;
            }
        }
        if (lowCycles >= 3) {
            alertOnce("drop", "⚠️ Три цикли поспіль кількість оголошень на регіон знизилася більш ніж на 70%. "
                    + "Було " + Math.round(baselinePerRegion) + ", зараз " + Math.round(perRegion) + ".");
        } else if (lowCycles == 0) {
            resolve("drop", "✅ Кількість оголошень на регіон знову вище порогу попередження.");
        }
    }

    private void checkIncident(SchedulerService.Incident incident, Instant completedAt) {
        if (incident == null) return;
        if (completedAt == null || completedAt.isBefore(incident.at())) {
            alertOnce("failure", "⚠️ Цикл розсилки перервано. Причина: " + incident.reason());
            if (activeAlerts.contains("failure")) reportedIncident = incident;
        } else if (activeAlerts.contains("failure")) {
            if (resolve("failure", "✅ Після збою цикл розсилки завершився успішно.")) reportedIncident = incident;
        } else if (!incident.equals(reportedIncident)
                && send("⚠️ Цикл розсилки переривався. Причина: " + incident.reason()
                + ". Наступний цикл уже завершився успішно.")) {
            reportedIncident = incident;
        }
    }

    private void source(String name, int count, boolean expected, boolean fresh) {
        if (count > 0) {
            observedSources.add(name);
            missing.remove(name);
            resolve(name, "✅ " + name + " знову дає оголошення.");
        } else if (expected || observedSources.contains(name)) {
            if (fresh) missing.merge(name, 1, Integer::sum);
            if (missing.getOrDefault(name, 0) >= 3) {
                alertOnce(name, "⚠️ " + name + " — 0 оголошень у всіх перевірених регіонах три цикли поспіль. "
                        + "Перевір доступність джерела та логи парсера.");
            }
        }
    }

    private void alertOnce(String key, String text) {
        if (!activeAlerts.contains(key) && send(text)) activeAlerts.add(key);
    }

    private boolean resolve(String key, String text) {
        return activeAlerts.contains(key) && send(text) && activeAlerts.remove(key);
    }

    private boolean send(String text) {
        try {
            telegramClient.execute(SendMessage.builder().chatId(adminId).text(text).build());
            return true;
        } catch (TelegramApiException | RuntimeException e) {
            log.warn("Could not deliver bot health alert to admin: {}", e.getClass().getSimpleName());
            return false;
        }
    }
}
