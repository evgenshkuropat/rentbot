package com.yourapp.rentbot.bot;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class AdminCommandTest {
    @ParameterizedTest
    @CsvSource({
            "/admin, ADMIN, 0", "/ADMIN_HEALTH, HEALTH, 0",
            "/admin_premium_status 8300000000, PREMIUM_STATUS, 8300000000",
            "/admin_sent 42, SENT, 42", "/admin_premium_payments, PREMIUM_PAYMENTS, 0",
            "/admin_owner_view 7, OWNER_VIEW, 7", "/admin_owner_archive 7, OWNER_ARCHIVE, 7",
            "/admin_owner_list, OWNER_LIST, 10", "/admin_owner_list 99, OWNER_LIST, 50",
            "/admin_reactivate, REACTIVATE, 50", "/admin_reactivate_inactive 3, REACTIVATE_INACTIVE, 3",
            "/admin_search_status, SEARCH_STATUS, 20", "/admin_milestone1500 200, MILESTONE1500, 100"
    })
    void recognizesCommandsAndLimits(String text, AdminCommand.Type type, long argument) {
        assertThat(AdminCommand.parse(text)).contains(new AdminCommand(type, argument));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/admin_owner_archive 12 34", "/admin_owner_archive -2", "/admin_owner_archive7",
            "/admin_sent 9223372036854775808", "/admin_sent", "/admin_sent 0", "/admin_reactivate_typo",
            "/admin_reactivate 0", "/admin_reactivate 3 extra", "/admin_milestone1500 wrong", "/admin_health 42"})
    void rejectsMalformedCommands(String text) {
        assertThat(AdminCommand.parse(text)).isEmpty();
    }
}
