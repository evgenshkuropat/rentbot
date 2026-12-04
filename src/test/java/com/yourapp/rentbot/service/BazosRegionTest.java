package com.yourapp.rentbot.service;

import com.yourapp.rentbot.domain.Region;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class BazosRegionTest {
    @Test void httpCooldownIsVisibleAndSurvivesCycleResetWithoutSpendingBudget() throws Exception {
        BazosParser parser = new BazosParser();
        var field = BazosParser.class.getDeclaredField("requestGate");
        field.setAccessible(true);
        ((SourceRequestGate) field.get(parser)).observe(429, "7200");
        parser.resetRateLimitCycle();
        assertThat(parser.isRateLimitedForCurrentCycle()).isTrue();
        assertThat(parser.currentSkipReason()).isEqualTo("rate_limited_cooldown");
        assertThat(parser.currentSkipRemainingSeconds()).isGreaterThan(7100);
        Region region = new Region(); region.setCode("ZLIN");
        assertThat(parser.fetchListings(region)).isEmpty();
        var budget = BazosParser.class.getDeclaredField("requestsMadeThisCycle");
        budget.setAccessible(true);
        assertThat(budget.getInt(parser)).isZero();
    }

    @Test void supportsCanonicalJablonecCodeAndLegacyAlias() {
        BazosParser parser = new BazosParser();
        Region region = new Region();
        region.setCode("JABLONEC_NAD_NISOU");
        var urls = parser.buildUrls(region);
        assertThat(urls).hasSize(2).allMatch(url -> url.contains("hlokalita=46601"));
        region.setCode("JABLONEC");
        assertThat(parser.buildUrls(region)).isEqualTo(urls);
    }
}
