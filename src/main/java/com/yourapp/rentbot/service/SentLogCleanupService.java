package com.yourapp.rentbot.service;

import com.yourapp.rentbot.repo.SentLogRepo;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Service
public class SentLogCleanupService {

    private static final Logger log = LoggerFactory.getLogger(SentLogCleanupService.class);

    private static final int BATCH_SIZE = 1000;
    private static final int MAX_BATCHES = 200;

    private final SentLogRepo sentLogRepo;
    private final int retentionDays;

    public SentLogCleanupService(
            SentLogRepo sentLogRepo,
            @Value("${rentbot.sent-log.retention-days:90}") int retentionDays
    ) {
        this.sentLogRepo = sentLogRepo;
        this.retentionDays = Math.max(30, retentionDays);
    }

    // каждый день в 03:00
    @Scheduled(cron = "0 0 3 * * *")
    public void cleanupOldSentLogs() {
        Instant cutoff = Instant.now().minus(retentionDays, ChronoUnit.DAYS);
        // Each repository call commits independently to bound lock duration.
        int deleted = 0;
        for (int batch = 0; batch < MAX_BATCHES; batch++) {
            int rows = sentLogRepo.deleteExpiredBatch(cutoff, BATCH_SIZE);
            deleted += rows;
            if (rows < BATCH_SIZE) break;
        }
        if (deleted == MAX_BATCHES * BATCH_SIZE) {
            log.warn("Sent log cleanup reached daily limit, check retention backlog: deletedRows={}", deleted);
        }

        log.info("Sent log cleanup completed: retentionDays={}, deletedRows={}", retentionDays, deleted);
    }
}
