package com.yourapp.rentbot.bot;

import com.yourapp.rentbot.domain.UserFilter;
import com.yourapp.rentbot.domain.PremiumSearch;
import com.yourapp.rentbot.domain.Region;
import com.yourapp.rentbot.domain.RegionGroup;
import com.yourapp.rentbot.repo.PremiumSearchRepo;
import com.yourapp.rentbot.repo.RegionRepo;
import com.yourapp.rentbot.repo.RegionGroupRepo;
import com.yourapp.rentbot.service.PremiumService;
import com.yourapp.rentbot.service.PremiumViewService;
import com.yourapp.rentbot.flow.FlowService;
import com.yourapp.rentbot.flow.FlowStep;
import com.yourapp.rentbot.i18n.Language;
import com.yourapp.rentbot.i18n.MessageService;
import com.yourapp.rentbot.repo.UserFilterRepo;
import com.yourapp.rentbot.service.AdminStatisticsService;
import com.yourapp.rentbot.service.ParserService;
import com.yourapp.rentbot.ui.Keyboards;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.send.SendPhoto;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;
import org.telegram.telegrambots.meta.api.objects.message.Message;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.meta.generics.TelegramClient;

import com.yourapp.rentbot.service.dto.ListingDto;
import com.yourapp.rentbot.service.NotificationService;
import com.yourapp.rentbot.service.ListingCacheService;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class WelcomeNavigationTest {
    private static final long USER_ID = 42L;
    private final RentBot bot = mock(RentBot.class, CALLS_REAL_METHODS);
    private final TelegramClient client = mock(TelegramClient.class);
    private final FlowService flow = mock(FlowService.class);
    private final UserFilter filter = new UserFilter();
    private final MessageService messages = new MessageService();

    @BeforeEach
    void setUp() {
        var repo = mock(UserFilterRepo.class);
        when(repo.findById(USER_ID)).thenReturn(Optional.of(filter));
        when(repo.findFullById(USER_ID)).thenReturn(Optional.of(filter));
        when(flow.getOrCreate(USER_ID)).thenReturn(filter);
        ReflectionTestUtils.setField(bot, "userFilterRepo", repo);
        ReflectionTestUtils.setField(bot, "flowService", flow);
        ReflectionTestUtils.setField(bot, "messageService", messages);
        ReflectionTestUtils.setField(bot, "telegramClient", client);
        ReflectionTestUtils.setField(bot, "searchCache", new InteractionCache<>(java.time.Duration.ofHours(6)));
        ReflectionTestUtils.setField(bot, "ownerListingFormHandler", mock(OwnerListingFormHandler.class));
    }

    @Test void sharedLinkOpensNormalOnboardingAndTracksStart() throws Exception {
        var metrics = mock(com.yourapp.rentbot.service.PremiumMetricsService.class);
        ReflectionTestUtils.setField(bot, "premiumMetricsService", metrics);
        sendText("/start share");
        verify(metrics).record(USER_ID, com.yourapp.rentbot.domain.PremiumEvent.Type.SHARE_LINK_START);
        verify(client).execute(any(SendPhoto.class));
    }

    @Test
    void firstStartAttachesLanguageChoiceToPhotoWithoutSendingAMenu() throws Exception {
        start();

        var photo = ArgumentCaptor.forClass(SendPhoto.class);
        verify(client).execute(photo.capture());
        assertThat(photo.getValue().getCaption()).isEqualTo(messages.get(Language.UA, "language.choose"));
        assertThat(photo.getValue().getReplyMarkup()).isEqualTo(Keyboards.languageKeyboard());
        verifyNoMoreInteractions(client);
    }

    @Test
    void firstStartFallsBackToTextWithTheSameLanguageChoices() throws Exception {
        when(client.execute(any(SendPhoto.class))).thenThrow(new TelegramApiException("Photo unavailable"));

        start();

        var text = ArgumentCaptor.forClass(SendMessage.class);
        verify(client).execute(text.capture());
        assertThat(text.getValue().getText()).isEqualTo(messages.get(Language.UA, "language.choose"));
        assertThat(text.getValue().getReplyMarkup()).isEqualTo(Keyboards.languageKeyboard());
    }

    @Test
    void returningStartOpensTheMenuWithoutResettingTheSavedSearch() throws Exception {
        filter.setOnboarded(true);
        filter.setStep(FlowStep.CONFIRM);

        start();

        var text = ArgumentCaptor.forClass(SendMessage.class);
        verify(client).execute(text.capture());
        assertThat(text.getValue().getReplyMarkup()).isEqualTo(Keyboards.persistentNavKeyboard(Language.UA));
        verify(flow, never()).reset(USER_ID);
        verifyNoMoreInteractions(client);
    }

    @Test
    void firstSearchConfirmationInstallsTheMenuEvenWhenThereAreNoListings() throws Exception {
        var parser = mock(ParserService.class);
        when(parser.findNewListings(USER_ID)).thenReturn(new ParserService.ManualResults(List.of(), null));
        when(flow.pretty(filter, Language.UA)).thenReturn("Saved search");
        ReflectionTestUtils.setField(bot, "parserService", parser);

        ReflectionTestUtils.invokeMethod(bot, "enableSubscriptionAndSendListings", USER_ID, USER_ID,
                filter, Language.UA);

        var text = ArgumentCaptor.forClass(SendMessage.class);
        verify(client, times(2)).execute(text.capture());
        assertThat(text.getAllValues().getFirst().getReplyMarkup())
                .isEqualTo(Keyboards.persistentNavKeyboard(Language.UA));
        assertThat(filter.isActive()).isTrue();
    }

    @Test void resumesBudgetInsteadOfResettingOnStart() throws Exception {
        filter.setOnboarded(true);
        filter.setStep(FlowStep.MAX_PRICE);
        filter.setLayout("2");
        start();
        assertThat(lastText().getReplyMarkup()).isEqualTo(Keyboards.priceKeyboard(Language.UA));
        verify(flow, never()).reset(USER_ID);
    }

    @Test void backMovesOneStepAndRepeatedOldButtonDoesNothing() throws Exception {
        ReflectionTestUtils.setField(bot, "filterEditMode", new InteractionCache<>(java.time.Duration.ofHours(6)));
        filter.setStep(FlowStep.MAX_PRICE);
        filter.setLayout("2");
        click("SETUP:BACK:MAX_PRICE");
        assertThat(filter.getStep()).isEqualTo(FlowStep.LAYOUT);
        assertThat(lastText().getReplyMarkup()).isEqualTo(Keyboards.layoutKeyboard(Language.UA));
        click("SETUP:BACK:MAX_PRICE");
        assertThat(filter.getStep()).isEqualTo(FlowStep.LAYOUT);
        verify(flow).save(filter);
    }

    @Test void oldSetupButtonsCannotOverwriteActiveSearch() throws Exception {
        filter.setStep(FlowStep.CONFIRM);
        filter.setOnboarded(true);
        filter.setActive(true);
        filter.setLayout("2");
        filter.setMaxPrice(15000);
        for (String action : List.of("ONBOARDING:START", "REGION:BRNO", "GROUP:BRNO_ALL",
                "LAYOUT:4", "PRICE:30000", "PRICE:bad", "SETUP:BACK:LAYOUT")) click(action);
        assertThat(filter.isActive()).isTrue();
        assertThat(filter.getMaxPrice()).isEqualTo(15000);
        assertThat(filter.getLayout()).isEqualTo("2");
        verify(flow, never()).save(any());
        verify(flow, never()).reset(USER_ID);
    }

    @Test void allLanguagesHaveLocalMessagesAndOnlyValidDirections() {
        for (var lang : Language.values()) {
            for (String key : List.of("button.expired", "favorites.expired", "city.unavailable")) {
                assertThat(messages.get(lang, key)).isNotBlank().isNotEqualTo(key);
            }
            var back = Keyboards.priceKeyboard(lang).getKeyboard().getLast().getFirst();
            assertThat(back.getCallbackData()).isEqualTo("SETUP:BACK:MAX_PRICE");
            for (int i = 0; i < 3; i++) {
                var buttons = Keyboards.listingPagerKeyboard("t", "owner:7", lang, "page", i, 3)
                        .getKeyboard().getLast();
                assertThat(buttons).hasSize(i == 1 ? 2 : 1);
                if (i > 0) assertThat(buttons.getFirst().getCallbackData()).isEqualTo("LISTING:PREV:page");
                if (i < 2) assertThat(buttons.getLast().getCallbackData()).isEqualTo("LISTING:NEXT:page");
            }
            assertThat(Keyboards.listingPagerKeyboard("t", "owner:7", lang, "page", 0, 1))
                    .isEqualTo(Keyboards.listingKeyboard("t", "owner:7", lang));
        }
    }

    @Test void oldArrowsCannotMoveNewResultsAndBackSkipsUnavailableFlat() throws Exception {
        ReflectionTestUtils.setField(bot, "listingCacheService", new ListingCacheService());
        var notifications = mock(NotificationService.class);
        ReflectionTestUtils.setField(bot, "notificationService", notifications);
        var rows = java.util.stream.IntStream.range(1, 4).mapToObj(i ->
                new ListingDto("Flat " + i, 15000, "https://example.test/" + i, "2+kk",
                        "Praha", "", "Sreality", null)).toList();
        when(notifications.isAvailableForDelivery(any())).thenReturn(true);
        ReflectionTestUtils.invokeMethod(bot, "startPagedSearch", USER_ID, USER_ID, new ParserService.ManualResults(rows, null));
        String old = arrow(lastText());
        ReflectionTestUtils.invokeMethod(bot, "startPagedSearch", USER_ID, USER_ID, new ParserService.ManualResults(rows, null));
        String next = arrow(lastText());
        click(old);
        assertThat(lastText().getText()).isEqualTo(messages.get(Language.UA, "button.expired"));
        click(next);
        assertThat(lastText().getText()).contains("Flat 2");
        click(arrow(lastText()));
        var third = lastText();
        assertThat(third.getText()).contains("Flat 3");
        when(notifications.isAvailableForDelivery(rows.get(1))).thenReturn(false);
        click(arrow(third));
        assertThat(lastText().getText()).contains("Flat 1");
    }

    @Test void expiredPremiumCannotOpenSecondSearchOrPageThroughMixedResults() throws Exception {
        var premium = mock(com.yourapp.rentbot.service.PremiumService.class);
        var notifications = mock(NotificationService.class);
        ReflectionTestUtils.setField(bot, "premiumService", premium);
        ReflectionTestUtils.setField(bot, "premiumViewService", new com.yourapp.rentbot.service.PremiumViewService());
        ReflectionTestUtils.setField(bot, "premiumMetricsService", mock(com.yourapp.rentbot.service.PremiumMetricsService.class));
        ReflectionTestUtils.setField(bot, "listingCacheService", new ListingCacheService());
        ReflectionTestUtils.setField(bot, "notificationService", notifications);
        when(notifications.isAvailableForDelivery(any())).thenReturn(true);
        var row = new ListingDto("Flat", 15000, "https://example.test/1", "2+kk",
                "Praha", "", "Sreality", null);
        var results = new ParserService.ManualResults(List.of(row, row), java.time.Instant.now().plusSeconds(120));
        ReflectionTestUtils.invokeMethod(bot, "startPagedSearch", USER_ID, USER_ID, results);
        String next = arrow(lastText());
        click(next);
        assertThat(lastText().getText()).isEqualTo(messages.get(Language.UA, "button.expired"));
        verify(notifications, times(1)).isAvailableForDelivery(any());
        click("SEARCH:PREMIUM");
        verify(premium, never()).findActiveSearch(anyLong());
        assertThat(lastText().getText()).contains("Premium");
    }

    @Test void emptyNewSearchInvalidatesPreviousButtons() throws Exception {
        ReflectionTestUtils.setField(bot, "listingCacheService", new ListingCacheService());
        var notifications = mock(NotificationService.class);
        ReflectionTestUtils.setField(bot, "notificationService", notifications);
        when(notifications.isAvailableForDelivery(any())).thenReturn(true);
        var row = new ListingDto("Flat", 15000, "https://example.test/1", "2+kk",
                "Praha", "", "Sreality", null);
        ReflectionTestUtils.invokeMethod(bot, "startPagedSearch", USER_ID, USER_ID, new ParserService.ManualResults(List.of(row, row), null));
        String old = arrow(lastText());
        var parser = mock(ParserService.class);
        when(parser.findNewListings(USER_ID)).thenReturn(new ParserService.ManualResults(List.of(), null));
        ReflectionTestUtils.setField(bot, "parserService", parser);
        ReflectionTestUtils.invokeMethod(bot, "findFreshListings", USER_ID);
        click(old);
        assertThat(lastText().getText()).isEqualTo(messages.get(Language.UA, "search.results.saved.empty"));
    }

    private String arrow(SendMessage message) {
        return ((InlineKeyboardMarkup) message.getReplyMarkup()).getKeyboard().getLast().getLast().getCallbackData();
    }

    private SendMessage lastText() throws Exception {
        var text = ArgumentCaptor.forClass(SendMessage.class);
        verify(client, atLeastOnce()).execute(text.capture());
        return text.getValue();
    }

    private UserFilterRepo prepareMainEdit() throws Exception {
        ReflectionTestUtils.setField(bot, "stopRequests", new InteractionCache<>(java.time.Duration.ofMinutes(15)));
        var users = mock(UserFilterRepo.class);
        var regions = mock(RegionRepo.class);
        var city = new Region();
        city.setCode("KOLIN");
        city.setTitle("Kolín");
        when(regions.findByPopularTrueOrderByTitleAsc()).thenReturn(List.of(city));
        when(regions.findByCode("KOLIN")).thenReturn(Optional.of(city));
        filter.setTelegramUserId(USER_ID);
        filter.setRegion(new Region());
        filter.getRegion().setTitle("Brno");
        filter.getRegion().setCode("BRNO");
        filter.setActive(true);
        filter.setOnboarded(true);
        filter.setStep(FlowStep.CONFIRM);
        filter.setLayout("1");
        filter.setMaxPrice(15000);
        when(users.findById(USER_ID)).thenReturn(Optional.of(filter));
        when(users.lockForPayment(USER_ID)).thenReturn(Optional.of(filter));
        var parser = mock(ParserService.class);
        when(parser.findNewListings(USER_ID)).thenReturn(new ParserService.ManualResults(List.of(), null));
        ReflectionTestUtils.setField(bot, "parserService", parser);
        ReflectionTestUtils.setField(bot, "flowService", new FlowService(users, regions));
        ReflectionTestUtils.setField(bot, "regionRepo", regions);
        ReflectionTestUtils.setField(bot, "filterEditMode", new InteractionCache<>(java.time.Duration.ofMinutes(30)));
        var sequence = new java.util.concurrent.atomic.AtomicInteger();
        when(client.execute(any(SendMessage.class))).thenAnswer(call -> {
            var sent = new Message();
            sent.setMessageId(sequence.incrementAndGet());
            return sent;
        });
        return users;
    }

    @Test
    void mainSearchSurvivesBackCancelAndStaleBudgetButtons() throws Exception {
        var users = prepareMainEdit();
        click("EDIT:CITY");
        click("MAIN:REGION:KOLIN", 1);
        click("MAIN:LAYOUT:3", 2);
        click("MAIN:SETUP:BACK:MAX_PRICE", 3);
        click("MAIN:CANCEL", 4);
        click("MAIN:PRICE:0", 3);
        assertThat(lastText().getText()).isEqualTo(messages.get(Language.UA, "button.expired"));

        click("CONFIRM:RESET");
        click("MAIN:REGION:KOLIN", 7);
        click("MAIN:LAYOUT:2", 8);
        click("MAIN:PRICE:0", 3);
        verify(users, never()).save(any());
        assertThat(filter.isActive()).isTrue();
        assertThat(filter.getStep()).isEqualTo(FlowStep.CONFIRM);
        assertThat(filter.getRegion().getCode()).isEqualTo("BRNO");
        assertThat(filter.getLayout()).isEqualTo("1");
        assertThat(filter.getMaxPrice()).isEqualTo(15000);

        click("MAIN:PRICE:0", 9);
        click("MAIN:PRICE:0", 9);
        verify(users).save(filter);
        assertThat(filter.isActive()).isTrue();
        assertThat(filter.getRegion().getCode()).isEqualTo("KOLIN");
        assertThat(filter.getLayout()).isEqualTo("2");
        assertThat(filter.getMaxPrice()).isZero();
    }

    @Test
    void stopInvalidatesPendingBudgetChange() throws Exception {
        var users = prepareMainEdit();
        click("EDIT:PRICE");
        assertThat(filter.isActive()).isTrue();
        verify(users, never()).save(any());
        click("MENU:STOP");
        click("STOP:CONFIRM", 2);
        click("MAIN:PRICE:25000", 1);
        assertThat(filter.isActive()).isFalse();
        assertThat(filter.getMaxPrice()).isEqualTo(15000);
        verify(users).lockForPayment(USER_ID);
    }

    @Test
    void stopAndResumeRejectSupersededCancelledAndReplayedActions() throws Exception {
        var users = prepareMainEdit();
        click("MENU:STOP");
        click("MENU:STOP");
        click("STOP:CONFIRM", 1);
        click("STOP:CANCEL", 2);
        click("STOP:CONFIRM", 2);
        click("CONFIRM:STOP");
        verify(users, never()).save(any());
        click("MENU:STOP");
        click("STOP:CONFIRM", 7);
        assertThat(filter.isActive()).isFalse();
        String resume = "SEARCH:RESUME:" + filter.getUpdatedAt();
        click(resume);
        assertThat(filter.isActive()).isTrue();
        click("STOP:CONFIRM", 7);
        assertThat(filter.isActive()).isTrue();
        filter.setActive(false);
        filter.setUpdatedAt(filter.getUpdatedAt().plusSeconds(10));
        click(resume);
        click("CONFIRM:SUBSCRIBE");
        assertThat(filter.isActive()).isFalse();
        verify(users, times(2)).save(filter);
    }

    @Test
    void quickPriceEditPreservesLayout() throws Exception {
        var users = prepareMainEdit();
        click("EDIT:PRICE");
        click("MAIN:PRICE:25000", 1);
        verify(users).save(filter);
        assertThat(filter.getMaxPrice()).isEqualTo(25000);
        assertThat(filter.getLayout()).isEqualTo("1");
    }

    @Test
    void quickDistrictEditPreservesLayoutAndBudget() throws Exception {
        var users = prepareMainEdit();
        var city = filter.getRegion();
        city.setHasDistricts(true);
        ReflectionTestUtils.setField(city, "id", 1L);
        var group = new RegionGroup();
        group.setRegion(city);
        group.setCode("BRNO_ALL");
        group.setTitle("Brno");
        var groups = mock(RegionGroupRepo.class);
        when(groups.findByRegionId(1L)).thenReturn(List.of(group));
        when(groups.findByCode("BRNO_ALL")).thenReturn(Optional.of(group));
        ReflectionTestUtils.setField(bot, "regionGroupRepo", groups);
        click("EDIT:DISTRICT");
        assertThat(filter.isActive()).isTrue();
        click("MAIN:GROUP:BRNO_ALL", 1);
        verify(users).save(filter);
        assertThat(filter.getRegionGroup()).isSameAs(group);
        assertThat(filter.getLayout()).isEqualTo("1");
        assertThat(filter.getMaxPrice()).isEqualTo(15000);
    }

    @Test
    void quickLayoutEditPreservesUnlimitedBudget() throws Exception {
        var users = prepareMainEdit();
        filter.setMaxPrice(0);
        click("EDIT:LAYOUT");
        assertThat(filter.isActive()).isTrue();
        click("MAIN:LAYOUT:2", 1);
        verify(users).save(filter);
        assertThat(filter.getLayout()).isEqualTo("2");
        assertThat(filter.getMaxPrice()).isZero();
    }

    @Test
    void secondSearchIsReplacedOnlyByCurrentBudgetButton() throws Exception {
        var users = mock(UserFilterRepo.class);
        var searches = mock(PremiumSearchRepo.class);
        var regions = mock(RegionRepo.class);
        var groups = mock(RegionGroupRepo.class);
        var old = new PremiumSearch();
        old.setTelegramUserId(USER_ID);
        old.setRegion(new Region());
        old.getRegion().setTitle("Kolín");
        old.setActive(true);
        old.setLayout("1");
        old.setMaxPrice(15000);
        filter.setTelegramUserId(USER_ID);
        filter.setPremiumUntil(java.time.Instant.now().plusSeconds(600));
        var prague = new Region();
        ReflectionTestUtils.setField(prague, "id", 1L);
        prague.setCode("PRAHA");
        prague.setTitle("Praha");
        prague.setHasDistricts(true);
        var district = new RegionGroup();
        district.setRegion(prague);
        district.setCode("PRAHA_1_3");
        district.setTitle("Praha 1-3");
        when(regions.findAll()).thenReturn(List.of(prague));
        when(regions.findByCode("PRAHA")).thenReturn(Optional.of(prague));
        when(groups.findByRegionId(1L)).thenReturn(List.of(district));
        when(groups.findByCode("PRAHA_1_3")).thenReturn(Optional.of(district));
        when(users.lockForPayment(USER_ID)).thenReturn(Optional.of(filter));
        when(searches.findByTelegramUserId(USER_ID)).thenReturn(Optional.of(old));
        when(searches.save(old)).thenReturn(old);
        ReflectionTestUtils.setField(bot, "premiumService", new PremiumService(users, searches));
        ReflectionTestUtils.setField(bot, "premiumViewService", new PremiumViewService());
        ReflectionTestUtils.setField(bot, "regionRepo", regions);
        ReflectionTestUtils.setField(bot, "regionGroupRepo", groups);
        ReflectionTestUtils.setField(bot, "searchDrafts", new InteractionCache<>(java.time.Duration.ofMinutes(30)));
        var sequence = new java.util.concurrent.atomic.AtomicInteger();
        when(client.execute(any(SendMessage.class))).thenAnswer(call -> {
            var sent = new Message();
            sent.setMessageId(sequence.incrementAndGet());
            return sent;
        });

        click("PREMIUM:SETUP");
        click("PREMIUM:REGION:PRAHA", 1);
        click("PREMIUM:GROUP:PRAHA_1_3", 2);
        click("PREMIUM:LAYOUT:2", 3);
        verifyNoInteractions(searches);
        click("PREMIUM:CANCEL_EDIT", 4);
        click("PREMIUM:PRICE:25000", 4);
        assertThat(lastText().getText()).isEqualTo(messages.get(Language.UA, "button.expired"));

        click("PREMIUM:SETUP");
        click("PREMIUM:REGION:PRAHA", 7);
        click("PREMIUM:GROUP:PRAHA_1_3", 8);
        click("PREMIUM:LAYOUT:3", 9);
        click("PREMIUM:PRICE:25000", 4);
        verify(searches, never()).save(any());
        assertThat(old.getRegion().getTitle()).isEqualTo("Kolín");
        assertThat(old.getLayout()).isEqualTo("1");
        assertThat(old.getMaxPrice()).isEqualTo(15000);
        assertThat(old.isActive()).isTrue();
        click("PREMIUM:PRICE:0", 10);
        click("PREMIUM:PRICE:18000", 10);
        verify(searches, times(1)).save(old);
        assertThat(old.getRegion()).isSameAs(prague);
        assertThat(old.getRegionGroup()).isSameAs(district);
        assertThat(old.getLayout()).isEqualTo("3");
        assertThat(old.getMaxPrice()).isZero();
        assertThat(old.isActive()).isTrue();
    }

    private void click(String data) {
        click(data, 0);
    }

    private void click(String data, int messageId) {
        var callback = mock(CallbackQuery.class);
        var message = mock(Message.class);
        when(message.getChatId()).thenReturn(USER_ID);
        when(message.getMessageId()).thenReturn(messageId);
        when(callback.getMessage()).thenReturn(message);
        when(callback.getFrom()).thenReturn(new User(USER_ID, "Test", false));
        when(callback.getId()).thenReturn("callback");
        when(callback.getData()).thenReturn(data);
        var update = new Update();
        update.setCallbackQuery(callback);
        ReflectionTestUtils.invokeMethod(bot, "onCallback", update);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/TEST", "🔍 Перевірити нові", "🔍 Новые квартиры", "🔍 Nové byty", "🔍 Check new"})
    void manualSearchKeepsPersistentNavigationWhenEmpty(String command) throws Exception {
        var parser = mock(ParserService.class);
        ReflectionTestUtils.setField(bot, "parserService", parser);
        when(parser.findNewListings(USER_ID)).thenReturn(new ParserService.ManualResults(List.of(), null));
        sendText(command);
        verify(parser).findNewListings(USER_ID);
        assertThat(lastText().getText()).isEqualTo(messages.get(Language.UA, "search.test.empty"));
        assertThat(lastText().getReplyMarkup()).isEqualTo(Keyboards.persistentNavKeyboard(Language.UA));
    }

    @Test
    void menuSearchKeepsInlineNavigationForEmptyResultsAndErrors() throws Exception {
        var parser = mock(ParserService.class);
        ReflectionTestUtils.setField(bot, "parserService", parser);
        ReflectionTestUtils.setField(bot, "filterEditMode", new InteractionCache<>(java.time.Duration.ofHours(6)));
        when(parser.findNewListings(USER_ID)).thenReturn(new ParserService.ManualResults(List.of(), null)).thenThrow(new java.io.IOException("offline"));
        click("MENU:NEW");
        assertThat(lastText().getText()).isEqualTo(messages.get(Language.UA, "search.new.empty"));
        assertThat(lastText().getReplyMarkup()).isEqualTo(Keyboards.mainMenuKeyboard(Language.UA));
        click("MENU:NEW");
        assertThat(lastText().getText()).isEqualTo(messages.get(Language.UA, "search.error"));
        assertThat(lastText().getReplyMarkup()).isEqualTo(Keyboards.mainMenuKeyboard(Language.UA));
    }

    @Test
    void adminReportSendsSummaryThenDiagnosticsWithSameCutoff() throws Exception {
        var stats = mock(AdminStatisticsService.class);
        ReflectionTestUtils.setField(bot, "adminId", USER_ID);
        ReflectionTestUtils.setField(bot, "adminStatistics", stats);
        var cutoff = java.time.Instant.EPOCH;
        when(stats.summary(0, 0)).thenReturn(new AdminStatisticsService.Summary("summary", cutoff));
        when(stats.diagnostics(cutoff)).thenReturn("diagnostics");
        sendText("/ADMIN");
        var sent = ArgumentCaptor.forClass(SendMessage.class);
        verify(client, times(2)).execute(sent.capture());
        assertThat(sent.getAllValues()).extracting(SendMessage::getText).containsExactly("summary", "diagnostics");
        assertThat(sent.getAllValues().getFirst().getReplyMarkup()).isEqualTo(Keyboards.persistentNavKeyboard(Language.UA));
        assertThat(sent.getValue().getReplyMarkup()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/admin", "/admin_health", "/admin_owner_archive 7", "/admin_reactivate"})
    void nonAdminCannotRunCommands(String command) throws Exception {
        ReflectionTestUtils.setField(bot, "adminId", 99L);
        sendText(command);
        assertThat(lastText().getText()).isEqualTo(messages.get(Language.UA, "access.denied"));
    }

    private void start() {
        sendText("/start");
    }

    private void sendText(String command) {
        var message = mock(Message.class);
        when(message.getFrom()).thenReturn(new User(USER_ID, "Test", false));
        when(message.getChatId()).thenReturn(USER_ID);
        when(message.getText()).thenReturn(command);
        var update = new Update();
        update.setMessage(message);
        ReflectionTestUtils.invokeMethod(bot, "onText", update);
    }
}
