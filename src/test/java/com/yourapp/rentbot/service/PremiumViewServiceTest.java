package com.yourapp.rentbot.service;

import com.yourapp.rentbot.i18n.Language;
import com.yourapp.rentbot.ui.Keyboards;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PremiumViewServiceTest {

    private final PremiumViewService view = new PremiumViewService();

    @Test void compactOfferKeepsBenefitsBeforePaymentInstructions() {
        for (var lang : Language.values()) {
            String offer = view.paymentIntro(lang);
            assertThat(offer).startsWith("⭐ Premium — 350 ⭐")
                    .contains("💎", "✅", "🔎", "⚡", "🏠", "🔑")
                    .doesNotContain("FREE / PREMIUM", "%d");
            assertThat(offer.indexOf("💎")).isLessThan(offer.indexOf("✅"));
            assertThat(offer.indexOf("✅")).isLessThan(offer.indexOf("⚡"));
            assertThat(offer.indexOf("⚡")).isLessThan(offer.indexOf("🏠"));
            assertThat(offer.indexOf("🏠")).isLessThan(offer.indexOf("🔑"));
            assertThat(offer.indexOf("🔑")).isLessThan(offer.indexOf("/terms"));
        }
    }

    @Test void transfersEnabledByDefaultWithExplicitOptOut() {
        var runner = new org.springframework.boot.test.context.runner.ApplicationContextRunner()
                .withUserConfiguration(PremiumTransfers.class)
                .withPropertyValues("PREMIUM_RB_ACCOUNT=123/5500", "PREMIUM_CESKA_ACCOUNT=123/0800",
                        "PREMIUM_PRIVATBANK_URL=https://example.org/privat",
                        "PREMIUM_PAYPAL_URL=https://example.org/paypal",
                        "PREMIUM_REVOLUT_URL=https://example.org/revolut");
        runner.run(ctx -> assertThat(ctx.getBean(PremiumTransfers.class).methods())
                .containsExactly("RAIFFEISEN", "CESKA_SPORITELNA", "PRIVATBANK", "PAYPAL", "REVOLUT"));
        runner.withPropertyValues("premium.bank.enabled=false")
                .run(ctx -> assertThat(ctx.getBean(PremiumTransfers.class).methods()).isEmpty());
    }

    @Test void configuredBankMethodsAppearAlongsideStarsInAllLanguages() {
        var methods = java.util.List.of("RAIFFEISEN", "CESKA_SPORITELNA", "PRIVATBANK", "PAYPAL", "REVOLUT");
        for (var lang : Language.values()) {
            var buttons = Keyboards.premiumPaymentMethodsKeyboard(lang, methods, view).getKeyboard();
            assertThat(buttons.stream().flatMap(java.util.Collection::stream).map(b -> b.getCallbackData()))
                    .containsExactly("PREMIUM:STARS", "BANK:METHOD:RAIFFEISEN", "BANK:METHOD:CESKA_SPORITELNA",
                            "BANK:METHOD:PRIVATBANK", "BANK:METHOD:PAYPAL", "BANK:METHOD:REVOLUT",
                            "PREMIUM:STARS_HELP", "PREMIUM:TERMS", "PREMIUM:SUPPORT");
        }
    }

    @Test void onlyStarsAreOfferedInAllLanguages() {
        for (var lang : Language.values()) {
            var buttons = Keyboards.premiumPaymentMethodsKeyboard(lang).getKeyboard();
            assertThat(buttons).hasSize(3);
            assertThat(buttons.stream().flatMap(java.util.Collection::stream).map(b -> b.getCallbackData()))
                    .containsExactly("PREMIUM:STARS", "PREMIUM:STARS_HELP", "PREMIUM:TERMS", "PREMIUM:SUPPORT");
            assertThat(view.starsHelp(lang)).contains("Google Play", "App Store", "@PremiumBot");
            assertThat(buttons.getFirst()).hasSize(1);
            var button = buttons.getFirst().getFirst();
            assertThat(button.getText()).contains("350 ⭐");
            assertThat(button.getCallbackData()).isEqualTo("PREMIUM:STARS");
            assertThat(button.getUrl()).isNull();
            assertThat(view.paymentIntro(lang)).contains("350 ⭐", "30", "🔎", "⚡", "🏠", "10", "🔑", "/terms", "/paysupport").doesNotContain("Kč");
            assertThat(view.terms(lang)).contains("350 Telegram Stars", "@evzen_cz");
        }
    }
}
