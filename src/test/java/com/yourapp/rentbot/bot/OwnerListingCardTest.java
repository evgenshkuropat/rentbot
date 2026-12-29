package com.yourapp.rentbot.bot;

import com.yourapp.rentbot.domain.OwnerListing;
import com.yourapp.rentbot.domain.UserFilter;
import com.yourapp.rentbot.i18n.Language;
import com.yourapp.rentbot.repo.UserFilterRepo;
import com.yourapp.rentbot.service.OwnerListingService;
import com.yourapp.rentbot.ui.Keyboards;
import com.yourapp.rentbot.ui.ListingCard;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;
import org.telegram.telegrambots.meta.api.objects.message.Message;
import org.telegram.telegrambots.meta.generics.TelegramClient;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class OwnerListingCardTest {
    @Test void ownerContactFitsCaptionAndButtonsKeepNavigation() {
        String contact = "c".repeat(500);
        for (var lang : Language.values()) {
            var card = ListingCard.format("a".repeat(500), 15000, "b".repeat(500),
                    "Owner", "today", "Premium", "1/20", lang, contact);
            assertThat(card.text()).contains(contact).hasSizeLessThanOrEqualTo(1024);
            for (var keyboard : List.of(Keyboards.listingKeyboard("t", "owner:7", lang),
                    Keyboards.listingPagerKeyboard("t", "owner:7", lang, "page", 1, 3),
                    Keyboards.favoriteKeyboard(7L, "owner:7", lang))) {
                var action = keyboard.getKeyboard().getFirst().getFirst();
                assertThat(action.getCallbackData()).isEqualTo("LISTING:OWNER:7");
                assertThat(action.getUrl()).isNull();
            }
            assertThat(Keyboards.listingKeyboard("t", "https://example.test/flat", lang)
                    .getKeyboard().getFirst().getFirst().getUrl()).isEqualTo("https://example.test/flat");
        }
    }

    @Test void oldDetailButtonStopsReturningContactAfterArchive() throws Exception {
        var client = mock(TelegramClient.class);
        var users = mock(UserFilterRepo.class);
        var owners = mock(OwnerListingService.class);
        var user = new UserFilter();
        user.setLanguage(Language.RU);
        when(users.findFullById(42L)).thenReturn(Optional.of(user));
        when(users.findById(42L)).thenReturn(Optional.of(user));
        var listing = new OwnerListing();
        listing.setStatus(OwnerListing.Status.APPROVED);
        listing.setTitle("Flat");
        listing.setDescription("a".repeat(2000));
        listing.setContact("@test_owner");
        when(owners.findById(7L)).thenReturn(Optional.of(listing));
        var bot = mock(RentBot.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(bot, "telegramClient", client);
        ReflectionTestUtils.setField(bot, "userFilterRepo", users);
        ReflectionTestUtils.setField(bot, "ownerListingService", owners);
        var message = mock(Message.class);
        when(message.getChatId()).thenReturn(42L);
        var callback = new CallbackQuery();
        callback.setId("details");
        callback.setFrom(new User(42L, "Test", false));
        callback.setMessage(message);
        callback.setData("LISTING:OWNER:7");
        var update = new Update();
        update.setCallbackQuery(callback);
        bot.consume(update);
        listing.setStatus(OwnerListing.Status.ARCHIVED);
        bot.consume(update);
        var sent = ArgumentCaptor.forClass(SendMessage.class);
        verify(client, times(2)).execute(sent.capture());
        assertThat(sent.getAllValues().getFirst().getText()).contains(listing.getDescription(), "@test_owner");
        assertThat(sent.getAllValues().getLast().getText()).doesNotContain("@test_owner", listing.getDescription());
    }
}
