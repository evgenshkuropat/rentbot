package com.yourapp.rentbot.service;

import com.yourapp.rentbot.service.dto.ListingSourceCounts;
import com.yourapp.rentbot.service.dto.SchedulerRunStats;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.meta.generics.TelegramClient;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class BotHealthMonitorTest {
    private final SchedulerService scheduler = mock(SchedulerService.class);
    private final ParserService parser = mock(ParserService.class);
    private final TelegramClient client = mock(TelegramClient.class);
    private final BotHealthMonitor monitor = new BotHealthMonitor(scheduler, parser, client, 42, 40, 60);
    private final Instant now = Instant.now();

    private void cycle(int minute, int volume, int idnes, int errors, int sent) {
        var regional = new ListingSourceCounts(volume, idnes, volume, volume, 0, 0, 0, 0, 0);
        var stats = new SchedulerRunStats(100, 80, 10, volume, volume, sent, 0, volume, volume,
                0, 0, regional, regional, SchedulerRunStats.Timing.EMPTY);
        var time = now.plusSeconds(minute * 60L);
        when(scheduler.completedCycle()).thenReturn(new SchedulerService.CycleSnapshot(time, stats, regional,
                Map.of(NotificationService.DeliveryOutcome.FAILED, errors)));
        monitor.checkAt(time);
    }

    private void messages(String... parts) throws Exception {
        var sent = ArgumentCaptor.forClass(SendMessage.class);
        verify(client, times(parts.length)).execute(sent.capture());
        for (int i = 0; i < parts.length; i++) {
            var message = sent.getAllValues().get(i);
            assertThat(message.getChatId()).isEqualTo("42");
            assertThat(message.getText()).contains(parts[i]);
        }
    }

    @Test void disabledSourceAndAlreadySentListingsDoNotTriggerAlerts() {
        for (int i = 0; i < 5; i++) cycle(i, 100, 0, 0, 0);
        verifyNoInteractions(client);
    }

    @Test void sourceNeedsThreeDistinctCyclesAndRecoversOnce() throws Exception {
        when(parser.isIdnesEnabled()).thenReturn(true);
        cycle(0, 100, 0, 0, 0);
        cycle(1, 100, 0, 0, 0);
        monitor.checkAt(now.plusSeconds(90));
        verifyNoInteractions(client);
        cycle(2, 100, 0, 0, 0);
        cycle(3, 100, 0, 0, 0);
        cycle(4, 100, 20, 0, 0);
        cycle(5, 100, 20, 0, 0);
        messages("iDNES — 0", "iDNES знову");
    }

    @Test void sustainedRegionalDropAndRecovery() throws Exception {
        cycle(0, 100, 0, 0, 0);
        for (int i = 1; i <= 4; i++) cycle(i, 25, 0, 0, 0);
        cycle(5, 95, 0, 0, 0);
        messages("70%", "вище порогу");
    }

    @Test void retryBothWarningAndRecoveryWithoutCountingCycleTwice() throws Exception {
        when(client.execute(any(SendMessage.class))).thenThrow(new TelegramApiException("offline"))
                .thenReturn(null).thenThrow(new IllegalStateException("offline")).thenReturn(null);
        cycle(0, 0, 0, 0, 0);
        cycle(1, 0, 0, 0, 0);
        monitor.checkAt(now.plusSeconds(70));
        cycle(2, 100, 0, 0, 0);
        monitor.checkAt(now.plusSeconds(150));
        monitor.checkAt(now.plusSeconds(155));
        messages("без результатів", "без результатів", "знову надходять", "знову надходять");
    }

    @Test void deliveryNeedsSuccessToResolve() throws Exception {
        cycle(0, 100, 0, 5, 0);
        cycle(1, 100, 0, 0, 0);
        messages("Жодної");
        cycle(2, 100, 0, 0, 2);
        messages("Жодної", "знову приймає");
    }

    @Test void startupFailureAndRecoveryAreReportedOnce() throws Exception {
        when(scheduler.lastIncident()).thenReturn(new SchedulerService.Incident(now, "database"));
        when(scheduler.completedCycle()).thenReturn(new SchedulerService.CycleSnapshot(null, null, null, Map.of()));
        monitor.checkAt(now);
        monitor.checkAt(now.plusSeconds(10));
        cycle(1, 100, 0, 0, 0);
        cycle(2, 100, 0, 0, 0);
        messages("database", "Після збою");
    }

    @Test void transientFailureBetweenChecksIsStillReported() throws Exception {
        when(scheduler.lastIncident()).thenReturn(new SchedulerService.Incident(now, "database"));
        cycle(1, 100, 0, 0, 0);
        cycle(2, 100, 0, 0, 0);
        messages("уже завершився");
    }

    @Test void startingAnotherCycleDoesNotClearStalledAlert() throws Exception {
        cycle(0, 100, 0, 0, 0);
        monitor.checkAt(now.plusSeconds(41 * 60));
        when(scheduler.isRunning()).thenReturn(true);
        when(scheduler.getStartedAt()).thenReturn(now.plusSeconds(42 * 60));
        monitor.checkAt(now.plusSeconds(43 * 60));
        messages("Немає завершеного");
        when(scheduler.isRunning()).thenReturn(false);
        cycle(44, 100, 0, 0, 0);
        messages("Немає завершеного", "знову завершує");
    }
}
