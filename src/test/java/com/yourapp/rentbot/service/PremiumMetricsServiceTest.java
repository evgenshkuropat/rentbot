package com.yourapp.rentbot.service;

import com.yourapp.rentbot.domain.PremiumEvent;
import com.yourapp.rentbot.repo.PremiumEventRepo;
import com.yourapp.rentbot.repo.UserFilterRepo;
import com.yourapp.rentbot.repo.PremiumSearchRepo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PremiumMetricsServiceTest {

    @Mock private PremiumEventRepo events;
    @Mock private UserFilterRepo users;
    @Mock private PremiumSearchRepo searches;

    @Test
    void successfulOpeningDoesNotHideEarlierClickWriteFailure() {
        org.mockito.Mockito.when(events.saveAndFlush(org.mockito.ArgumentMatchers.any()))
                .thenThrow(new org.springframework.dao.DataIntegrityViolationException("Rejected",
                        new java.sql.SQLException("Check constraint", "23514")))
                .thenReturn(null);
        var service = new PremiumMetricsService(events, users, searches);
        service.record(42L, PremiumEvent.Type.CONTEXTUAL_OFFER_CLICKED);
        service.record(42L, PremiumEvent.Type.OPENED);
        assertThat(service.diagnostics()).contains("OPENED", "CONTEXTUAL_OFFER_CLICKED", "23514");
    }

    @Test
    void successfulSecondSearchEventHasVisibleDiagnostic() {
        var service = new PremiumMetricsService(events, users, searches);
        service.record(42L, PremiumEvent.Type.SECOND_SEARCH_OFFER_CLICKED);
        org.mockito.Mockito.verify(events).saveAndFlush(org.mockito.ArgumentMatchers.any());
        assertThat(service.diagnostics()).contains("Premium analytics v2", "SECOND_SEARCH_OFFER_CLICKED");
    }

    @Test
    void failedAnalyticsWriteDoesNotBreakUserNavigation() {
        org.mockito.Mockito.when(events.saveAndFlush(org.mockito.ArgumentMatchers.any()))
                .thenThrow(new org.springframework.dao.DataIntegrityViolationException("Rejected",
                        new java.sql.SQLException("Check constraint", "23514")));
        var service = new PremiumMetricsService(events, users, searches);
        org.assertj.core.api.Assertions.assertThatCode(() -> service.record(42L, PremiumEvent.Type.SECOND_SEARCH_OFFER_SHOWN))
                .doesNotThrowAnyException();
        assertThat(service.diagnostics()).contains("SECOND_SEARCH_OFFER_SHOWN", "23514");
    }

    @Test
    void analyticsTransactionFailureDoesNotInterruptCheckout() {
        when(events.saveAndFlush(org.mockito.ArgumentMatchers.any()))
                .thenThrow(new org.springframework.transaction.CannotCreateTransactionException("offline"));
        var service = new PremiumMetricsService(events, users, searches);
        service.record(42L, PremiumEvent.Type.STARS_CLICKED);
        assertThat(service.diagnostics()).contains("помилка STARS_CLICKED");
    }

    @Test
    void buildsPremiumFunnelAndExpiryMetrics() {
        Instant now = Instant.parse("2026-09-29T10:00:00Z");
        Instant cutoff = now.minusSeconds(30L * 24 * 60 * 60);
        Instant expiry = now.plusSeconds(7L * 24 * 60 * 60);
        PremiumMetricsService service = new PremiumMetricsService(events, users, searches);

        when(events.countDistinctUsersByTypeSince(PremiumEvent.Type.OPENED, cutoff)).thenReturn(11L);
        when(events.countDistinctUsersByTypeSince(PremiumEvent.Type.CONTEXTUAL_OFFER_SHOWN, cutoff)).thenReturn(8L);
        when(events.countDistinctUsersByTypeSince(PremiumEvent.Type.CONTEXTUAL_OFFER_CLICKED, cutoff)).thenReturn(5L);
        when(events.countDistinctUsersByTypeSince(PremiumEvent.Type.PAYMENT_METHOD_SELECTED, cutoff)).thenReturn(7L);
        when(events.countDistinctUsersByTypeSince(PremiumEvent.Type.REQUEST_SUBMITTED, cutoff)).thenReturn(4L);
        when(events.countDistinctUsersByTypeSince(PremiumEvent.Type.APPROVED, cutoff)).thenReturn(3L);
        when(events.countDistinctUsersByTypeSince(PremiumEvent.Type.REJECTED, cutoff)).thenReturn(1L);
        when(users.countByPremiumUntilAfter(now)).thenReturn(9L);
        when(users.countByPremiumUntilAfterAndPremiumUntilLessThanEqual(now, expiry)).thenReturn(2L);
        when(searches.countActiveForPremiumUsers(now)).thenReturn(6L);
        when(events.countEventsByTypeSince(PremiumEvent.Type.SECOND_SEARCH_OFFER_SHOWN, cutoff)).thenReturn(20L);
        when(events.countDistinctUsersByTypeSince(PremiumEvent.Type.SECOND_SEARCH_OFFER_SHOWN, cutoff)).thenReturn(12L);
        when(events.countEventsByTypeSince(PremiumEvent.Type.SECOND_SEARCH_OFFER_CLICKED, cutoff)).thenReturn(4L);
        when(events.countDistinctUsersByTypeSince(PremiumEvent.Type.SECOND_SEARCH_OFFER_CLICKED, cutoff)).thenReturn(3L);

        assertThat(service.since(cutoff, now, expiry)).isEqualTo(
                new PremiumMetricsService.PremiumMetrics(11, 8, 5, 7, 4, 3, 1, 9, 2, 6, 20, 12, 4, 3));
    }

    @Test
    void detectsWhetherContextualOfferWasAlreadyShown() {
        PremiumMetricsService service = new PremiumMetricsService(events, users, searches);
        when(events.existsByTelegramUserIdAndType(42L, PremiumEvent.Type.CONTEXTUAL_OFFER_SHOWN))
                .thenReturn(true);

        assertThat(service.hasContextualOffer(42L)).isTrue();
        assertThat(service.hasContextualOffer(null)).isFalse();
    }
}
