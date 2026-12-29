package com.yourapp.rentbot.service;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.List;
import java.util.Map;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.assertThat;

class PremiumEventSchemaUpdaterTest {
    @Test void upgradesOnlyLegacyPaymentStatusChecks() {
        var jdbc = mock(JdbcTemplate.class);
        String old = "status = ANY (ARRAY['PENDING', 'REJECTED', 'APPROVED'])";
        when(jdbc.queryForList(contains("premium_payment_requests"))).thenReturn(List.of(
                Map.of("conname", "legacy", "expression", old),
                Map.of("conname", "updated", "expression", old + " OR status = 'OPEN'"),
                Map.of("conname", "other", "expression", "length(status) > 0")));
        new PremiumEventSchemaUpdater(jdbc).run(null);
        var sql = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(jdbc).execute(sql.capture());
        assertThat(sql.getValue()).contains("ALTER TABLE premium_payment_requests", "legacy", old, "status = 'OPEN'");
    }

    @Test void extendsOldCheckAndPreservesExistingExpression() {
        var jdbc = mock(JdbcTemplate.class);
        String old = "type IN ('OPENED', 'CONTEXTUAL_OFFER_SHOWN', 'APPROVED')";
        when(jdbc.queryForList(anyString())).thenReturn(List.of(Map.of("conname", "premium_events_type_check", "expression", old)));
        new PremiumEventSchemaUpdater(jdbc).run(null);
        var sql = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(jdbc, times(2)).execute(sql.capture());
        assertThat(sql.getAllValues().get(0)).contains("DROP CONSTRAINT \"premium_events_type_check\"");
        assertThat(sql.getAllValues().get(1)).contains(old, "SECOND_SEARCH_OFFER_SHOWN", "SECOND_SEARCH_OFFER_CLICKED",
                "STARS_CLICKED", "STARS_INVOICE_SENT", "STARS_INVOICE_FAILED", "STARS_CHECKOUT_OK",
                "STARS_CHECKOUT_REJECTED", "STARS_REVIEW");
    }
    @Test void repairsContextualEventsEvenWhenSecondSearchTypesAlreadyExist() {
        var jdbc = mock(JdbcTemplate.class);
        String old = "type IN ('OPENED', 'SECOND_SEARCH_OFFER_SHOWN', 'SECOND_SEARCH_OFFER_CLICKED', 'LEGACY_EVENT')";
        when(jdbc.queryForList(anyString())).thenReturn(List.of(Map.of("conname", "old_check", "expression", old)));
        new PremiumEventSchemaUpdater(jdbc).run(null);
        var sql = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(jdbc, times(2)).execute(sql.capture());
        assertThat(sql.getAllValues().get(1)).contains(old, "'CONTEXTUAL_OFFER_SHOWN'", "'CONTEXTUAL_OFFER_CLICKED'",
                "'PAYMENT_METHOD_SELECTED'", "'REQUEST_SUBMITTED'", "'APPROVED'", "'REJECTED'");
    }

    @Test void updatesEveryEnumCheckAndEscapesConstraintNames() {
        var jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForList(anyString())).thenReturn(List.of(
                Map.of("conname", "first", "expression", "type IN ('OPENED')"),
                Map.of("conname", "second\"check", "expression", "type IN ('OPENED', 'SECOND_SEARCH_OFFER_SHOWN')")));
        new PremiumEventSchemaUpdater(jdbc).run(null);
        var sql = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(jdbc, times(4)).execute(sql.capture());
        assertThat(sql.getAllValues().get(2)).isEqualTo("ALTER TABLE premium_events DROP CONSTRAINT \"second\"\"check\"");
        assertThat(sql.getAllValues().get(3)).contains("'CONTEXTUAL_OFFER_SHOWN'");
    }

    @Test void leavesCurrentOrUnrelatedChecksUntouched() {
        var jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForList(anyString())).thenReturn(List.of(
                Map.of("conname", "current", "expression", "type IN (" + java.util.Arrays.stream(com.yourapp.rentbot.domain.PremiumEvent.Type.values())
                        .map(type -> "'" + type.name() + "'").collect(java.util.stream.Collectors.joining(", ")) + ")"),
                Map.of("conname", "other", "expression", "length(type) > 0")));
        new PremiumEventSchemaUpdater(jdbc).run(null);
        verify(jdbc, never()).execute(anyString());
    }
}
