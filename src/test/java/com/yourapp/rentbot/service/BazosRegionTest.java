package com.yourapp.rentbot.service;

import com.yourapp.rentbot.domain.Region;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class BazosRegionTest {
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
