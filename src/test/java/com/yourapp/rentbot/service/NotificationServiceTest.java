package com.yourapp.rentbot.service;

import com.yourapp.rentbot.domain.UserFilter;
import com.yourapp.rentbot.repo.SentLogRepo;
import com.yourapp.rentbot.repo.UserFilterRepo;
import com.yourapp.rentbot.service.dto.ListingDto;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.telegram.telegrambots.meta.generics.TelegramClient;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.ArgumentMatchers.any;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock
    private TelegramClient telegramClient;
    @Mock
    private SentLogRepo sentLogRepo;
    @Mock
    private UserFilterRepo userFilterRepo;
    @Mock
    private ListingCacheService listingCacheService;
    @Mock
    private RealFreeParser realFreeParser;

    @org.junit.jupiter.api.BeforeEach
    void currentSearch() {
        org.mockito.Mockito.lenient().when(userFilterRepo.existsByTelegramUserIdAndActiveAndUpdatedAt(
                org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyBoolean(), any())).thenReturn(true);
    }

    @Test
    void stoppedOrEditedDuringCycleDoesNotReserveOrSend() {
        var user = activeUser(101L);
        when(userFilterRepo.existsByTelegramUserIdAndActiveAndUpdatedAt(101L, true, null)).thenReturn(false);
        assertThat(service().sendWithOutcome(user, listing("https://example.test/old"), false))
                .isEqualTo(NotificationService.DeliveryOutcome.INACTIVE_USER);
        verify(sentLogRepo, org.mockito.Mockito.never()).saveAndFlush(any());
        verifyNoInteractions(telegramClient, listingCacheService);
    }

    @Test
    void failedHistoryWriteAfterSuccessfulPhotoDoesNotSendTextAgain() throws Exception {
        var row = photoListing("https://images.example/flat.jpg");
        when(listingCacheService.put(row)).thenReturn("token");
        when(sentLogRepo.confirmDelivery(any(), any())).thenThrow(new IllegalStateException("History unavailable"));

        assertThat(service().sendWithOutcome(activeUser(100L), row, false))
                .isEqualTo(NotificationService.DeliveryOutcome.SENT_UNRECORDED);
        verify(telegramClient).execute(any(org.telegram.telegrambots.meta.api.methods.send.SendPhoto.class));
        org.mockito.Mockito.verifyNoMoreInteractions(telegramClient);
        verify(sentLogRepo).confirmDelivery(any(), any());
    }

    @Test
    void retriesOnlyAcceptedDeliveryConfirmationBeforeExpiryCleanup() throws Exception {
        var clock = new java.util.concurrent.atomic.AtomicLong(1000);
        var bot = new NotificationService(telegramClient, sentLogRepo, userFilterRepo,
                listingCacheService, realFreeParser, clock::get);
        var row = listing("https://example.test/retry");
        when(listingCacheService.put(row)).thenReturn("token");
        when(sentLogRepo.saveAndFlush(any())).thenAnswer(call -> {
            var reservation = call.getArgument(0, com.yourapp.rentbot.domain.SentLog.class);
            org.springframework.test.util.ReflectionTestUtils.setField(reservation, "id", 45L);
            return reservation;
        });
        var acceptedAt = java.time.Instant.ofEpochMilli(clock.get());
        when(sentLogRepo.confirmDelivery(45L, acceptedAt))
                .thenThrow(new IllegalStateException("commit failed"))
                .thenThrow(new IllegalStateException("still unavailable"))
                .thenReturn(1);
        assertThat(bot.sendWithOutcome(activeUser(100L), row, false))
                .isEqualTo(NotificationService.DeliveryOutcome.SENT_UNRECORDED);
        assertThat(bot.pendingConfirmations()).isOne();
        clock.addAndGet(1_801_000);
        bot.releaseExpiredReservations();
        verify(sentLogRepo).releaseExpiredExcept(java.time.Instant.ofEpochMilli(clock.get()), java.util.List.of(45L));
        assertThat(bot.pendingConfirmations()).isOne();
        bot.releaseExpiredReservations();
        assertThat(bot.pendingConfirmations()).isZero();
        verify(sentLogRepo, org.mockito.Mockito.times(3)).confirmDelivery(45L, acceptedAt);
        verify(sentLogRepo).releaseExpired(java.time.Instant.ofEpochMilli(clock.get()));
        verify(telegramClient).execute(any(org.telegram.telegrambots.meta.api.methods.send.SendMessage.class));
        org.mockito.Mockito.verifyNoMoreInteractions(telegramClient);
    }

    @Test
    void failedTextDeliveryIsReportedWithoutMarkingSent() throws Exception {
        var row = listing("https://example.test/failed");
        when(telegramClient.execute(any(org.telegram.telegrambots.meta.api.methods.send.SendMessage.class)))
                .thenThrow(new org.telegram.telegrambots.meta.exceptions.TelegramApiException("Server error"));
        assertThat(service().sendWithOutcome(activeUser(100L), row, false)).isEqualTo(NotificationService.DeliveryOutcome.UNCERTAIN);
        verify(sentLogRepo, org.mockito.Mockito.never()).confirmDelivery(any(), any());
    }

    @Test
    void doesNotSendListingThatWasAlreadySentToUser() {
        NotificationService service = service();
        UserFilter user = activeUser(101L);
        ListingDto listing = listing("https://example.test/listing/1");
        when(sentLogRepo.existsByTelegramUserIdAndListingKey(101L, listing.link())).thenReturn(true);

        assertThat(service.sendWithOutcome(user, listing, false)).isEqualTo(NotificationService.DeliveryOutcome.ALREADY_SENT);

        verifyNoInteractions(telegramClient, listingCacheService, userFilterRepo);
    }

    @Test
    void doesNotSendToUserWithStoppedMainSearch() {
        NotificationService service = service();
        UserFilter user = activeUser(102L);
        user.setActive(false);

        assertThat(service.sendWithOutcome(user, listing("https://example.test/listing/2"), false)).isEqualTo(NotificationService.DeliveryOutcome.INACTIVE_USER);

        verifyNoInteractions(telegramClient, sentLogRepo, listingCacheService, userFilterRepo);
    }

    @Test
    void doesNotDeliverExpiredRealFreeEvenWhenTitleAlreadyHasLayout() {
        var listing = realFreeListing();
        when(realFreeParser.availabilityFor(listing)).thenReturn(RealFreeParser.Availability.INACTIVE);
        assertThat(service().sendWithOutcome(activeUser(103L), listing, false)).isEqualTo(NotificationService.DeliveryOutcome.UNAVAILABLE);
        verifyNoInteractions(telegramClient, listingCacheService, userFilterRepo);
        verify(sentLogRepo, org.mockito.Mockito.never()).confirmDelivery(any(), any());
    }

    @Test
    void unknownRealFreeStatusDoesNotMarkListingAsSent() {
        var listing = realFreeListing();
        when(realFreeParser.availabilityFor(listing)).thenReturn(RealFreeParser.Availability.UNKNOWN);
        assertThat(service().sendIfNotSent(activeUser(104L), listing)).isFalse();
        verifyNoInteractions(telegramClient, listingCacheService, userFilterRepo);
        verify(sentLogRepo, org.mockito.Mockito.never()).confirmDelivery(any(), any());
    }

    @Test
    void deliversVerifiedActiveRealFreeAndRecordsSuccessfulSend() throws Exception {
        when(sentLogRepo.confirmDelivery(any(), any())).thenReturn(1);
        var listing = realFreeListing();
        when(realFreeParser.availabilityFor(listing)).thenReturn(RealFreeParser.Availability.ACTIVE);
        when(listingCacheService.put(listing)).thenReturn("token");
        assertThat(service().sendWithOutcome(activeUser(105L), listing, false)).isEqualTo(NotificationService.DeliveryOutcome.SENT);
        verify(telegramClient).execute(any(org.telegram.telegrambots.meta.api.methods.send.SendMessage.class));
        verify(sentLogRepo).confirmDelivery(any(), any());
    }

    @Test
    void skipsRealFreeNetworkCheckForAlreadySentListingAndForOtherSources() {
        var listing = realFreeListing();
        when(sentLogRepo.existsByTelegramUserIdAndListingKey(106L, listing.link())).thenReturn(true);
        assertThat(service().sendIfNotSent(activeUser(106L), listing)).isFalse();
        assertThat(service().isAvailableForDelivery(listing("https://example.test/other"))).isTrue();
        verifyNoInteractions(realFreeParser, telegramClient);
    }

    @Test
    void cachesPhotoDownloadFailureAcrossUsersAndRetriesAfterExpiry() throws Exception {
        when(sentLogRepo.confirmDelivery(any(), any())).thenReturn(1);
        var now = new java.util.concurrent.atomic.AtomicLong(1);
        NotificationService service = new NotificationService(telegramClient, sentLogRepo, userFilterRepo,
                listingCacheService, realFreeParser, now::get);
        var row = photoListing("https://images.example/flat.jpg");
        when(listingCacheService.put(any())).thenReturn("token");
        when(telegramClient.execute(any(org.telegram.telegrambots.meta.api.methods.send.SendPhoto.class)))
                .thenThrow(new org.telegram.telegrambots.meta.exceptions.TelegramApiException("[400] Bad Request: failed to get HTTP URL content"));
        assertThat(service.sendIfNotSent(activeUser(201), row)).isTrue();
        assertThat(service.sendIfNotSent(activeUser(202), row)).isTrue();
        verify(telegramClient, org.mockito.Mockito.times(1)).execute(any(org.telegram.telegrambots.meta.api.methods.send.SendPhoto.class));
        verify(telegramClient, org.mockito.Mockito.times(2)).execute(any(org.telegram.telegrambots.meta.api.methods.send.SendMessage.class));
        verify(sentLogRepo, org.mockito.Mockito.times(2)).confirmDelivery(any(), any());
        now.addAndGet(30 * 60 * 1000L);
        assertThat(service.sendIfNotSent(activeUser(203), row)).isTrue();
        verify(telegramClient, org.mockito.Mockito.times(2)).execute(any(org.telegram.telegrambots.meta.api.methods.send.SendPhoto.class));
    }

    @Test
    void photoRateLimitPausesDeliveriesAndOffersWithoutTextFallback() throws Exception {
        when(sentLogRepo.confirmDelivery(any(), any())).thenReturn(1);
        var now = new java.util.concurrent.atomic.AtomicLong(1);
        var service = new NotificationService(telegramClient, sentLogRepo, userFilterRepo,
                listingCacheService, realFreeParser, now::get);
        var row = photoListing("https://images.example/flat.jpg");
        when(listingCacheService.put(any())).thenReturn("token");
        var api = org.mockito.Mockito.mock(org.telegram.telegrambots.meta.exceptions.TelegramApiRequestException.class);
        when(api.getErrorCode()).thenReturn(429);
        when(api.getParameters()).thenReturn(new org.telegram.telegrambots.meta.api.objects.ResponseParameters(null, 17));
        when(telegramClient.execute(any(org.telegram.telegrambots.meta.api.methods.send.SendPhoto.class)))
                .thenThrow(api).thenReturn(null);
        assertThat(service.sendWithOutcome(activeUser(204), row, false)).isEqualTo(NotificationService.DeliveryOutcome.RATE_LIMITED);
        verify(sentLogRepo).delete(any());
        now.addAndGet(16_999);
        assertThat(service.sendIfNotSent(activeUser(205), row)).isFalse();
        assertThat(service.sendPremiumOffer(activeUser(205), "Premium", null)).isFalse();
        verify(telegramClient, org.mockito.Mockito.never()).execute(any(org.telegram.telegrambots.meta.api.methods.send.SendMessage.class));
        verify(telegramClient).execute(any(org.telegram.telegrambots.meta.api.methods.send.SendPhoto.class));
        now.incrementAndGet();
        assertThat(service.sendIfNotSent(activeUser(204), row)).isTrue();
        verify(telegramClient, org.mockito.Mockito.times(2)).execute(any(org.telegram.telegrambots.meta.api.methods.send.SendPhoto.class));
    }

    @Test
    void photoTimeoutKeepsReservationWithoutSendingAnotherMessage() throws Exception {
        var row = photoListing("https://images.example/flat.jpg");
        when(listingCacheService.put(row)).thenReturn("token");
        when(telegramClient.execute(any(org.telegram.telegrambots.meta.api.methods.send.SendPhoto.class)))
                .thenThrow(new org.telegram.telegrambots.meta.exceptions.TelegramApiException("Read timed out"));
        assertThat(service().sendWithOutcome(activeUser(204), row, false)).isEqualTo(NotificationService.DeliveryOutcome.UNCERTAIN);
        verify(telegramClient, org.mockito.Mockito.never()).execute(any(org.telegram.telegrambots.meta.api.methods.send.SendMessage.class));
        verify(sentLogRepo).saveAndFlush(any());
        verify(sentLogRepo, org.mockito.Mockito.never()).delete(any());
    }

    @Test
    void blockedUserDoesNotPoisonPhotoForOtherUsers() throws Exception {
        when(sentLogRepo.confirmDelivery(any(), any())).thenReturn(1);
        var service = service();
        var row = photoListing("https://images.example/flat.jpg");
        when(listingCacheService.put(any())).thenReturn("token");
        when(telegramClient.execute(any(org.telegram.telegrambots.meta.api.methods.send.SendPhoto.class)))
                .thenThrow(new org.telegram.telegrambots.meta.exceptions.TelegramApiException("Forbidden: bot was blocked by the user"))
                .thenReturn(null);
        assertThat(service.sendIfNotSent(activeUser(206), row)).isFalse();
        assertThat(service.sendIfNotSent(activeUser(207), row)).isTrue();
        verify(telegramClient, org.mockito.Mockito.times(2)).execute(any(org.telegram.telegrambots.meta.api.methods.send.SendPhoto.class));
        verify(telegramClient, org.mockito.Mockito.never()).execute(any(org.telegram.telegrambots.meta.api.methods.send.SendMessage.class));
    }

    @Test
    void missingReservationAfterAcceptanceIsReportedWithoutRetry() throws Exception {
        var row = listing("https://example.test/missing");
        when(listingCacheService.put(row)).thenReturn("token");
        assertThat(service().sendWithOutcome(activeUser(100L), row, false))
                .isEqualTo(NotificationService.DeliveryOutcome.SENT_UNRECORDED);
        verify(telegramClient).execute(any(org.telegram.telegrambots.meta.api.methods.send.SendMessage.class));
        org.mockito.Mockito.verifyNoMoreInteractions(telegramClient);
    }

    @Test
    void gracefulShutdownRetriesOnlyDatabaseWriteEvenAfterTemporaryOutage() throws Exception {
        var bot = service();
        var row = listing("https://example.test/shutdown");
        when(listingCacheService.put(row)).thenReturn("token");
        when(sentLogRepo.saveAndFlush(any())).thenAnswer(call -> {
            var reservation = call.getArgument(0, com.yourapp.rentbot.domain.SentLog.class);
            org.springframework.test.util.ReflectionTestUtils.setField(reservation, "id", 99L);
            return reservation;
        });
        when(sentLogRepo.confirmDelivery(org.mockito.ArgumentMatchers.eq(99L), any()))
                .thenThrow(new IllegalStateException("commit failed")).thenReturn(1);
        assertThat(bot.sendWithOutcome(activeUser(100L), row, false))
                .isEqualTo(NotificationService.DeliveryOutcome.SENT_UNRECORDED);
        bot.flushBeforeShutdown();
        assertThat(bot.pendingConfirmations()).isZero();
        verify(sentLogRepo, org.mockito.Mockito.times(2)).confirmDelivery(any(), any());
        verify(sentLogRepo, org.mockito.Mockito.never()).releaseExpired(any());
        verify(telegramClient).execute(any(org.telegram.telegrambots.meta.api.methods.send.SendMessage.class));
        org.mockito.Mockito.verifyNoMoreInteractions(telegramClient);
    }

    private static ListingDto photoListing(String photo) {
        return new ListingDto("Byt", 15000, "https://example.test/flat", "2+kk", "Praha", photo, "Bezrealitky", null);
    }

    private static ListingDto realFreeListing() {
        return new ListingDto("Byt 2+kk", 15000, "https://realfree.cz/inzerat/flat", "2+kk", "Praha", "", "RealFree", null);
    }

    private NotificationService service() {
        return new NotificationService(telegramClient, sentLogRepo, userFilterRepo, listingCacheService, realFreeParser);
    }

    private static UserFilter activeUser(long id) {
        UserFilter user = new UserFilter();
        user.setTelegramUserId(id);
        user.setActive(true);
        return user;
    }

    private static ListingDto listing(String link) {
        return new ListingDto(
                "Pronájem bytu 2+kk",
                20_000,
                link,
                "2",
                "Praha",
                null,
                "Sreality",
                LocalDateTime.now()
        );
    }
}
