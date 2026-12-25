package com.yourapp.rentbot.service;

import com.yourapp.rentbot.domain.PremiumEvent;
import com.yourapp.rentbot.repo.PremiumEventRepo;
import com.yourapp.rentbot.repo.UserFilterRepo;
import com.yourapp.rentbot.repo.PremiumSearchRepo;
import org.springframework.stereotype.Service;
import java.time.Instant;

@Service
public class PremiumMetricsService {
    private volatile String lastWrite = "Подій після запуску ще не записували";

    private volatile String lastFailure;

    public String diagnostics() {
        String failure = lastFailure;
        return "Premium analytics v2: " + lastWrite
                + (failure == null ? "" : "\nОстання помилка після запуску: " + failure);
    }

    private final PremiumEventRepo events;
    private final UserFilterRepo users;
    private final PremiumSearchRepo searches;

    public PremiumMetricsService(PremiumEventRepo events, UserFilterRepo users, PremiumSearchRepo searches) {
        this.events = events;
        this.users = users;
        this.searches = searches;
    }

    public void record(Long userId, PremiumEvent.Type type) {
        if (userId == null) return;
        PremiumEvent event = new PremiumEvent();
        event.setTelegramUserId(userId);
        event.setType(type);
        event.setCreatedAt(Instant.now());
        try {
            events.saveAndFlush(event);
            lastWrite = "збережено " + type + " / " + Instant.now();
            org.slf4j.LoggerFactory.getLogger(getClass()).info("Premium event saved user={} type={}", userId, type);
        } catch (org.springframework.dao.DataAccessException e) {
            Throwable cause = e.getMostSpecificCause();
            String state = cause instanceof java.sql.SQLException sql ? sql.getSQLState() : "unknown";
            lastWrite = "помилка " + type + " / SQLSTATE=" + state;
            lastFailure = type + " / SQLSTATE=" + state + " / " + Instant.now();
            org.slf4j.LoggerFactory.getLogger(getClass()).warn(
                    "Premium event save failed user={} type={} sqlState={} errorType={}",
                    userId, type, state, e.getClass().getSimpleName());
        }
    }

    public boolean hasContextualOffer(Long userId) {
        return userId != null && events.existsByTelegramUserIdAndType(userId, PremiumEvent.Type.CONTEXTUAL_OFFER_SHOWN);
    }

    public PremiumMetrics since(Instant cutoff, Instant now, Instant expiringBefore) {
        return new PremiumMetrics(
                count(cutoff, PremiumEvent.Type.OPENED),
                count(cutoff, PremiumEvent.Type.CONTEXTUAL_OFFER_SHOWN),
                count(cutoff, PremiumEvent.Type.CONTEXTUAL_OFFER_CLICKED),
                count(cutoff, PremiumEvent.Type.PAYMENT_METHOD_SELECTED),
                count(cutoff, PremiumEvent.Type.REQUEST_SUBMITTED),
                count(cutoff, PremiumEvent.Type.APPROVED),
                count(cutoff, PremiumEvent.Type.REJECTED),
                users.countByPremiumUntilAfter(now),
                users.countByPremiumUntilAfterAndPremiumUntilLessThanEqual(now, expiringBefore),
                searches.countActiveForPremiumUsers(now),
                events.countEventsByTypeSince(PremiumEvent.Type.SECOND_SEARCH_OFFER_SHOWN, cutoff),
                count(cutoff, PremiumEvent.Type.SECOND_SEARCH_OFFER_SHOWN),
                events.countEventsByTypeSince(PremiumEvent.Type.SECOND_SEARCH_OFFER_CLICKED, cutoff),
                count(cutoff, PremiumEvent.Type.SECOND_SEARCH_OFFER_CLICKED)
        );
    }

    private long count(Instant cutoff, PremiumEvent.Type type) {
        return events.countDistinctUsersByTypeSince(type, cutoff);
    }

    public record PremiumMetrics(long opened, long contextualOfferShown, long contextualOfferClicked,
                                 long paymentMethodSelected, long requestSubmitted,
                                 long approved, long rejected, long activeNow, long expiringWithin7Days,
                                 long secondSearchConfigured, long secondSearchOfferShown,
                                 long secondSearchOfferShownUsers, long secondSearchOfferClicked,
                                 long secondSearchOfferClickedUsers) { }
}
