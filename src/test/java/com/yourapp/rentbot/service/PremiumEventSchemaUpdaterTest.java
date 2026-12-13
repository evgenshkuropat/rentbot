package com.yourapp.rentbot.service;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.List;
import java.util.Map;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.assertThat;

class PremiumEventSchemaUpdaterTest {
    @Test void extendsOldCheckAndPreservesExistingExpression() {
        var jdbc = mock(JdbcTemplate.class);
        String old = "type IN ('OPENED', 'CONTEXTUAL_OFFER_SHOWN', 'APPROVED')";
        when(jdbc.queryForList(anyString())).thenReturn(List.of(Map.of("conname", "premium_events_type_check", "expression", old)));
        new PremiumEventSchemaUpdater(jdbc).run(null);
        var sql = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(jdbc, times(2)).execute(sql.capture());
        assertThat(sql.getAllValues().get(0)).contains("DROP CONSTRAINT \"premium_events_type_check\"");
        assertThat(sql.getAllValues().get(1)).contains(old, "SECOND_SEARCH_OFFER_SHOWN", "SECOND_SEARCH_OFFER_CLICKED");
    }
    @Test void leavesCurrentOrUnrelatedChecksUntouched() {
        var jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForList(anyString())).thenReturn(List.of(
                Map.of("conname", "current", "expression", "OPENED CONTEXTUAL_OFFER_SHOWN SECOND_SEARCH_OFFER_SHOWN SECOND_SEARCH_OFFER_CLICKED"),
                Map.of("conname", "other", "expression", "length(type) > 0")));
        new PremiumEventSchemaUpdater(jdbc).run(null);
        verify(jdbc, never()).execute(anyString());
    }
}
