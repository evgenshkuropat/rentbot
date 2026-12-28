package com.yourapp.rentbot.service.dto;

public record SchedulerRunStats(
        int usersProcessed,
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
        ListingSourceCounts filteredBaseSources,
        ListingSourceCounts finalSources,
        Timing timing
) {
    public record Timing(long cycleMs, long bazosWarmupMs, long regionsMs, long firstSentMs,
                         long averageReadyToSentMs, long maxReadyToSentMs) {
        public static final Timing EMPTY = new Timing(0, 0, 0, -1, -1, -1);
    }
}
