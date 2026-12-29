package com.yourapp.rentbot.bot;

import com.yourapp.rentbot.i18n.Language;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

class BroadcastMessagesTest {
    @ParameterizedTest
    @EnumSource(Language.class)
    void remindersKeepTheFilterAndOnlyPremiumGetsTheOwnerNote(Language lang) {
        String summary = "Kolín • 2+kk • 15000 Kč";
        assertThat(BroadcastMessages.reactivationText(summary, lang)).endsWith(summary);
        assertThat(BroadcastMessages.inactiveReactivationText(summary, lang)).endsWith(summary);
        assertThat(BroadcastMessages.searchStatusText(summary, false, 4, lang))
                .contains("4").doesNotContain("🏡").endsWith(summary);
        assertThat(BroadcastMessages.searchStatusText(summary, true, 7, lang))
                .contains("7", "🏡").endsWith(summary);
    }
}
