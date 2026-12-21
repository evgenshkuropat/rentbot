package com.yourapp.rentbot.service;

import com.yourapp.rentbot.repo.SearchStopFeedbackRepo;
import com.yourapp.rentbot.i18n.Language;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class SearchStopFeedbackServiceTest {
    @Test void answerBelongsToUserAndOnlyFirstAnswerIsAccepted() {
        var repo = mock(SearchStopFeedbackRepo.class);
        when(repo.answer(eq(7L), eq(42L), eq("FOUND_HOME"), any())).thenReturn(1, 0);
        var service = new SearchStopFeedbackService(repo);
        assertThat(service.answer(42L, "STOP_REASON:7:FOUND_HOME")).isTrue();
        assertThat(service.answer(42L, "STOP_REASON:7:FOUND_HOME")).isFalse();
        assertThat(service.answer(99L, "STOP_REASON:7:FOUND_HOME")).isFalse();
        assertThat(service.answer(42L, "STOP_REASON:x:FOUND_HOME")).isFalse();
        assertThat(service.answer(42L, "STOP_REASON:7:BOGUS")).isFalse();
        verify(repo, times(3)).answer(anyLong(), anyLong(), anyString(), any());
    }
    @Test void everyLanguageHasFourOptionalReasonsWithStableCallbacks() {
        var service = new SearchStopFeedbackService(mock(SearchStopFeedbackRepo.class));
        for (var lang : Language.values()) {
            assertThat(service.question(lang)).isNotBlank();
            assertThat(service.keyboard(7L, lang).getKeyboard().stream().flatMap(java.util.Collection::stream)
                    .map(b -> b.getCallbackData())).containsExactly(
                    "STOP_REASON:7:FOUND_HOME", "STOP_REASON:7:PAUSE", "STOP_REASON:7:IRRELEVANT", "STOP_REASON:7:TOO_MANY");
        }
    }
}
