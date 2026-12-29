package com.yourapp.rentbot.service;

import com.yourapp.rentbot.domain.PremiumSearch;
import com.yourapp.rentbot.domain.Region;
import com.yourapp.rentbot.domain.RegionGroup;
import org.springframework.transaction.annotation.Transactional;
import com.yourapp.rentbot.domain.UserFilter;
import com.yourapp.rentbot.repo.PremiumSearchRepo;
import com.yourapp.rentbot.repo.UserFilterRepo;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.List;

@Service
public class PremiumService {
    private final UserFilterRepo userFilterRepo;
    private final PremiumSearchRepo premiumSearchRepo;

    public PremiumService(UserFilterRepo userFilterRepo, PremiumSearchRepo premiumSearchRepo) {
        this.userFilterRepo = userFilterRepo;
        this.premiumSearchRepo = premiumSearchRepo;
    }

    public boolean isActive(UserFilter user) {
        return user != null && user.getPremiumUntil() != null && user.getPremiumUntil().isAfter(Instant.now());
    }

    public UserFilter activate(UserFilter user, int days) {
        Instant now = Instant.now();
        Instant startsAt = user.getPremiumUntil() != null && user.getPremiumUntil().isAfter(now)
                ? user.getPremiumUntil() : now;
        user.setPremiumUntil(startsAt.plus(Math.max(1, days), ChronoUnit.DAYS));
        user.setPremiumActivatedAt(now);
        user.setPremiumExpiryReminderSentAt(null);
        if (findActiveSearch(user.getTelegramUserId()).isEmpty()) {
            user.setPremiumSecondSearchReminderSentAt(null);
        }
        return userFilterRepo.save(user);
    }

    public Optional<PremiumSearch> findActiveSearch(Long userId) {
        return premiumSearchRepo.findByTelegramUserIdAndActiveTrue(userId);
    }

    public Optional<PremiumSearch> findSearch(Long userId) {
        return premiumSearchRepo.findByTelegramUserId(userId);
    }

    public List<PremiumSearch> activeSearchesForWarmup() {
        return premiumSearchRepo.findByActiveTrue().stream()
                .filter(search -> search.getTelegramUserId() != null)
                .toList();
    }

    @Transactional
    public Optional<PremiumSearch> saveCompletedSearch(Long userId, Region region, RegionGroup group,
                                                       String layout, int price) {
        if (region == null || layout == null || !layout.matches("ROOM|[1-4]") || price < 0 || price > 100_000
                || (group != null && (region.getId() == null || !region.getId().equals(group.getRegion().getId())))) {
            throw new IllegalArgumentException("Invalid second search");
        }
        // Serialize with subscription changes and recheck access at the point of saving.
        var user = userFilterRepo.lockForPayment(userId).orElse(null);
        if (!isActive(user)) return Optional.empty();
        var search = premiumSearchRepo.findByTelegramUserId(userId).orElseGet(PremiumSearch::new);
        search.setTelegramUserId(userId);
        search.setRegion(region);
        search.setRegionGroup(group);
        search.setLayout(layout);
        search.setMaxPrice(price);
        search.setActive(true);
        search.setUpdatedAt(Instant.now());
        return Optional.of(premiumSearchRepo.save(search));
    }

    public UserFilter asFilter(UserFilter user, PremiumSearch search) {
        UserFilter filter = new UserFilter();
        filter.setTelegramUserId(user.getTelegramUserId());
        filter.setLanguage(user.getLanguage());
        filter.setActive(true);
        filter.setOnboarded(true);
        filter.setRegion(search.getRegion());
        filter.setRegionGroup(search.getRegionGroup());
        filter.setLayout(search.getLayout());
        filter.setMaxPrice(search.getMaxPrice());
        return filter;
    }
}
