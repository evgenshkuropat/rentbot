package com.yourapp.rentbot.service;

import com.yourapp.rentbot.domain.FavoriteListing;
import com.yourapp.rentbot.repo.FavoriteListingRepo;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(showSql = false, properties = {
        "spring.config.name=repost-test", "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
class FavoriteRemovalTest {
    @Autowired FavoriteListingRepo repo;

    @Test void removalUsesSavedRecordAndOwnerEvenAfterReAddingTheSameLink() {
        var service = new FavoriteService(repo);
        var first = add("Aa");
        var second = add("BB");
        assertThat(first.getLink().hashCode()).isEqualTo(second.getLink().hashCode());
        assertThat(service.removeFavorite(2L, first.getId())).isFalse();
        assertThat(service.removeFavorite(1L, first.getId())).isTrue();
        var replacement = add("Aa");
        assertThat(service.removeFavorite(1L, first.getId())).isFalse();
        assertThat(service.getFavorites(1L)).extracting(FavoriteListing::getId)
                .containsExactlyInAnyOrder(second.getId(), replacement.getId());
    }

    private FavoriteListing add(String suffix) {
        var fav = new FavoriteListing();
        fav.setTitle("Flat");
        fav.setTelegramUserId(1L);
        fav.setLink("https://example.test/" + suffix);
        fav.setCreatedAt(java.time.Instant.now());
        return repo.saveAndFlush(fav);
    }
}
