package com.yourapp.rentbot.repo;

import com.yourapp.rentbot.domain.FavoriteListing;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FavoriteListingRepo extends JpaRepository<FavoriteListing, Long> {

    List<FavoriteListing> findAllByTelegramUserIdOrderByCreatedAtDesc(Long telegramUserId);

    boolean existsByTelegramUserIdAndLink(Long telegramUserId, String link);

    long countByTelegramUserId(Long telegramUserId);

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("delete from FavoriteListing f where f.telegramUserId = ?1 and f.id = ?2")
    int removeOwnedFavorite(Long userId, Long favoriteId);
}
