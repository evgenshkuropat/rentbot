package com.yourapp.rentbot.service;

import com.yourapp.rentbot.i18n.Language;
import com.yourapp.rentbot.ui.Keyboards;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PremiumViewServiceTest {

    private final PremiumViewService view = new PremiumViewService();

    @Test
    void everyVisiblePaymentMethodCanReachARecognizedPaidCallback() {
        for (var lang : Language.values()) {
            for (var row : Keyboards.premiumPaymentMethodsKeyboard(lang).getKeyboard()) {
                for (var button : row) {
                    String method = button.getCallbackData().substring("PREMIUM:METHOD:".length());
                    assertThat(view.isPaymentMethod(method)).isTrue();
                    assertThat(view.paymentInstructions(lang, method)).contains("99 Kč");
                    assertThat(Keyboards.premiumPaymentConfirmationKeyboard(view.paymentMethodTitle(method),
                            view.paymentUrl(method), lang).getKeyboard().stream().flatMap(java.util.Collection::stream)
                            .map(b -> b.getCallbackData()).filter(java.util.Objects::nonNull))
                            .contains("PREMIUM:PAID:" + method);
                }
            }
        }
    }

    @Test
    void ceskaSporitelnaTransferCanBeSelectedAndConfirmedInEveryLanguage() {
        assertThat(view.isPaymentMethod("CESKA_SPORITELNA")).isTrue();
        assertThat(view.paymentUrl("CESKA_SPORITELNA")).isNull();
        for (Language language : Language.values()) {
            assertThat(view.paymentInstructions(language, "CESKA_SPORITELNA"))
                    .contains("99 Kč", "6096691033/0800")
                    .doesNotContain("IBAN", "SWIFT", "GIBACZPX");
            assertThat(Keyboards.premiumPaymentMethodsKeyboard(language).getKeyboard().stream()
                    .flatMap(java.util.Collection::stream))
                    .anySatisfy(button -> assertThat(button.getCallbackData()).isEqualTo("PREMIUM:METHOD:CESKA_SPORITELNA"));
            assertThat(Keyboards.premiumPaymentConfirmationKeyboard(
                    view.paymentMethodTitle("CESKA_SPORITELNA"), null, language).getKeyboard().stream()
                    .flatMap(java.util.Collection::stream))
                    .anySatisfy(button -> assertThat(button.getCallbackData()).isEqualTo("PREMIUM:PAID:CESKA_SPORITELNA"));
        }
    }

    @Test
    void paymentInstructionsAreShortAndClearInEveryLanguage() {
        for (Language language : Language.values()) {
            String text = view.paymentInstructions(language, "RAIFFEISEN");

            assertThat(text).contains("99 Kč", "972026002/5500", "1️⃣", "2️⃣");
            assertThat(text).doesNotContain("Telegram ID");
        }
    }

    @Test
    void paymentConfirmationKeepsOneClearSubmissionAction() {
        var keyboard = Keyboards.premiumPaymentConfirmationKeyboard("Revolut", "https://example.test/pay", Language.CZ);
        var buttons = keyboard.getKeyboard().stream().flatMap(java.util.Collection::stream).toList();

        assertThat(buttons).anySatisfy(button -> {
            assertThat(button.getCallbackData()).isEqualTo("PREMIUM:PAID:REVOLUT");
            assertThat(button.getText()).contains("aktivovat Premium");
        });
    }
}
