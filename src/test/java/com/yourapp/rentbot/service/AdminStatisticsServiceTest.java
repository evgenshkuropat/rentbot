package com.yourapp.rentbot.service;

import com.yourapp.rentbot.repo.UserFilterRepo;
import com.yourapp.rentbot.service.dto.ListingSourceCounts;
import com.yourapp.rentbot.service.dto.ParserRunStats;
import com.yourapp.rentbot.service.dto.SchedulerRunStats;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class AdminStatisticsServiceTest {
    @Test
    void rendersCountsAndDiagnosticsBeforeFirstCompletedCycle() {
        var users = mock(UserFilterRepo.class);
        var counts = mock(UserFilterRepo.UserStats.class);
        when(users.userStats(any(), any())).thenReturn(counts);
        when(counts.getUsers()).thenReturn(100L);
        when(counts.getActive()).thenReturn(42L);
        var parser = mock(ParserService.class);
        when(parser.getLastRunStats()).thenReturn(ParserRunStats.empty());
        var scheduler = mock(SchedulerService.class);
        when(scheduler.getLastRunStats()).thenReturn(new SchedulerRunStats(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
                ListingSourceCounts.empty(), ListingSourceCounts.empty(), SchedulerRunStats.Timing.EMPTY));
        var stats = new AdminStatisticsService(users, mock(FavoriteService.class), mock(OwnerListingService.class),
                mock(NotificationService.class), mock(SupportMetricsService.class, RETURNS_DEEP_STUBS),
                mock(ReactivationMetricsService.class, RETURNS_DEEP_STUBS),
                mock(SearchStatusMetricsService.class, RETURNS_DEEP_STUBS),
                mock(PremiumMetricsService.class, RETURNS_DEEP_STUBS), parser, scheduler,
                mock(StarPaymentService.class), mock(SearchStopFeedbackService.class));
        var report = stats.summary(3, 25);
        assertThat(report.text()).contains("Усього користувачів: 100", "Неактивних: 58",
                "Конверсія в активну підписку: 42%", "Користувачів у searchCache: 3", "Оголошень у searchCache: 25");
        assertThat(stats.diagnostics(report.premiumCutoff())).contains("Вже надсилали або зарезервовано: 0");
        assertThat(stats.healthStatusText()).contains("Потребує перевірки", "Останній повний цикл: —");
    }
}
