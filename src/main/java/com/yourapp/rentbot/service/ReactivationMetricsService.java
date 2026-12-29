package com.yourapp.rentbot.service;

import com.yourapp.rentbot.domain.ReactivationEvent;
import com.yourapp.rentbot.repo.ReactivationEventRepo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Service
public class ReactivationMetricsService {
    private static final Logger log = LoggerFactory.getLogger(ReactivationMetricsService.class);
    private final ReactivationEventRepo events;

    public ReactivationMetricsService(ReactivationEventRepo events) {
        this.events = events;
    }

    public void record(Long userId, ReactivationEvent.Type type) {
        ReactivationEvent event = new ReactivationEvent();
        event.setTelegramUserId(userId);
        event.setType(type);
        event.setCreatedAt(Instant.now());
        try {
            events.save(event);
        } catch (DataAccessException | TransactionException ex) {
            log.warn("Failed to record event {} ({})", type, ex.getClass().getSimpleName());
        }
    }

    public ReactivationMetrics since(Instant cutoff) {
        return new ReactivationMetrics(
                events.countByTypeAndCreatedAtAfter(ReactivationEvent.Type.SENT, cutoff),
                events.countDistinctUsersByTypeSince(ReactivationEvent.Type.SENT, cutoff),
                events.countByTypeAndCreatedAtAfter(ReactivationEvent.Type.CLICKED, cutoff),
                events.countDistinctUsersByTypeSince(ReactivationEvent.Type.CLICKED, cutoff),
                events.countByTypeAndCreatedAtAfter(ReactivationEvent.Type.ACTIVATED, cutoff),
                events.countDistinctUsersByTypeSince(ReactivationEvent.Type.ACTIVATED, cutoff)
        );
    }

    public record ReactivationMetrics(long sent, long uniqueSentUsers, long clicked,
                                      long uniqueClickedUsers, long activated,
                                      long uniqueActivatedUsers) { }
}
