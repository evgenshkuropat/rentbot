package com.yourapp.rentbot.service;

import com.yourapp.rentbot.domain.PremiumSearch;
import com.yourapp.rentbot.domain.Region;
import com.yourapp.rentbot.domain.UserFilter;
import com.yourapp.rentbot.i18n.Language;
import com.yourapp.rentbot.repo.PremiumSearchRepo;
import com.yourapp.rentbot.repo.UserFilterRepo;
import com.yourapp.rentbot.ui.Keyboards;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PremiumServiceTest {

    @Mock
    private UserFilterRepo userFilterRepo;
    @Mock
    private PremiumSearchRepo premiumSearchRepo;

    @Test
    void activatesThirtyDayPremiumAccess() {
        PremiumService service = new PremiumService(userFilterRepo, premiumSearchRepo);
        UserFilter user = user(11L);
        when(userFilterRepo.save(any(UserFilter.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.activate(user, 30);

        assertThat(service.isActive(user)).isTrue();
        assertThat(Duration.between(Instant.now(), user.getPremiumUntil()).toDays()).isBetween(29L, 30L);
    }

    @Test
    void extendsExistingPremiumInsteadOfReplacingRemainingAccess() {
        PremiumService service = new PremiumService(userFilterRepo, premiumSearchRepo);
        UserFilter user = user(13L);
        Instant previousExpiry = Instant.now().plus(Duration.ofDays(10));
        user.setPremiumUntil(previousExpiry);
        user.setPremiumExpiryReminderSentAt(Instant.now());
        when(userFilterRepo.save(any(UserFilter.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.activate(user, 30);

        assertThat(user.getPremiumExpiryReminderSentAt()).isNull();
        assertThat(Duration.between(previousExpiry, user.getPremiumUntil()).toDays()).isBetween(29L, 30L);
    }

    @Test
    void createsSecondSearchAndConvertsItToIndependentFilter() {
        PremiumService service = new PremiumService(userFilterRepo, premiumSearchRepo);
        UserFilter user = user(12L);
        Region brno = new Region();
        brno.setCode("BRNO");
        brno.setTitle("Brno");

        when(premiumSearchRepo.findByTelegramUserId(12L)).thenReturn(Optional.empty());
        when(premiumSearchRepo.save(any(PremiumSearch.class))).thenAnswer(invocation -> invocation.getArgument(0));

        user.setPremiumUntil(Instant.now().plusSeconds(120));
        when(userFilterRepo.lockForPayment(12L)).thenReturn(Optional.of(user));
        PremiumSearch search = service.saveCompletedSearch(12L, brno, null, "2", 20_000).orElseThrow();
        assertThat(search.isActive()).isTrue();

        UserFilter independent = service.asFilter(user, search);

        assertThat(independent.getTelegramUserId()).isEqualTo(12L);
        assertThat(independent.getRegion().getCode()).isEqualTo("BRNO");
        assertThat(independent.getLayout()).isEqualTo("2");
        assertThat(independent.getMaxPrice()).isEqualTo(20_000);
        assertThat(independent.isActive()).isTrue();
    }

    @Test
    void expiryAtSaveLeavesStoredSearchUntouched() {
        var user = user(12L);
        user.setPremiumUntil(Instant.EPOCH);
        when(userFilterRepo.lockForPayment(12L)).thenReturn(Optional.of(user));
        var service = new PremiumService(userFilterRepo, premiumSearchRepo);
        assertThat(service.saveCompletedSearch(12L, new Region(), null, "ROOM", 0)).isEmpty();
        org.mockito.Mockito.verifyNoInteractions(premiumSearchRepo);
    }

    @Test
    void rendersPremiumSetupAction() {
        var callbacks = Keyboards.premiumActiveKeyboard(Language.CZ).getKeyboard().stream()
                .flatMap(java.util.Collection::stream)
                .map(button -> button.getCallbackData())
                .toList();

        assertThat(callbacks).containsExactly("PREMIUM:SETUP");
    }

    @Test
    void ignoresBrokenPremiumSearchRecordsWithoutUserId() {
        PremiumService service = new PremiumService(userFilterRepo, premiumSearchRepo);
        PremiumSearch valid = new PremiumSearch();
        valid.setTelegramUserId(14L);
        PremiumSearch broken = new PremiumSearch();

        when(premiumSearchRepo.findByActiveTrue()).thenReturn(java.util.List.of(valid, broken));

        assertThat(service.activeSearchesForWarmup()).containsExactly(valid);
    }

    private static UserFilter user(long id) {
        UserFilter user = new UserFilter();
        user.setTelegramUserId(id);
        user.setLanguage(Language.CZ);
        return user;
    }
}
