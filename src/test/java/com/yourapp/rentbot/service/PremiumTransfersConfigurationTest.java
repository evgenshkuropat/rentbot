package com.yourapp.rentbot.service;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;

class PremiumTransfersConfigurationTest {
    @Test void existingDestinationsAreAvailableWithoutAdditionalConfiguration() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.register(PremiumTransfers.class);
            context.refresh();
            assertThat(context.getBean(PremiumTransfers.class).methods())
                    .contains("RAIFFEISEN", "PRIVATBANK", "PAYPAL", "REVOLUT");
        }
    }

    @Test void explicitDisableStillHidesAllTransferMethods() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test", Map.of("premium.bank.enabled", "false")));
            context.register(PremiumTransfers.class);
            context.refresh();
            assertThat(context.getBean(PremiumTransfers.class).methods()).isEmpty();
        }
    }
}
