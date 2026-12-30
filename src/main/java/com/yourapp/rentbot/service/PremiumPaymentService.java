package com.yourapp.rentbot.service;

import com.yourapp.rentbot.domain.PremiumPaymentRequest;
import com.yourapp.rentbot.domain.UserFilter;
import com.yourapp.rentbot.repo.PremiumPaymentRequestRepo;
import com.yourapp.rentbot.repo.UserFilterRepo;
import jakarta.transaction.Transactional;
import org.springframework.stereotype.Service;
import java.time.Instant;
import java.util.Optional;
import java.util.List;

@Service
public class PremiumPaymentService {
    private final PremiumPaymentRequestRepo repo; private final UserFilterRepo users; private final PremiumService premium;
    public PremiumPaymentService(PremiumPaymentRequestRepo repo, UserFilterRepo users, PremiumService premium) { this.repo = repo; this.users = users; this.premium = premium; }
    public boolean pending(long userId) {
        return repo.findFirstByTelegramUserIdAndStatusOrderByIdDesc(userId, PremiumPaymentRequest.Status.PENDING).isPresent();
    }

    @Transactional
    public Optional<PremiumPaymentRequest> open(long userId, String method) {
        var user = users.lockForPayment(userId).orElseThrow();
        if (pending(userId)) return Optional.empty();
        var current = repo.findFirstByTelegramUserIdOrderByIdDesc(userId)
                .filter(row -> row.getStatus() == PremiumPaymentRequest.Status.OPEN)
                .filter(row -> user.getPremiumActivatedAt() == null || row.getCreatedAt().isAfter(user.getPremiumActivatedAt()));
        if (current.isPresent() && method.equals(current.get().getPaymentMethod())) return current;
        var request = new PremiumPaymentRequest();
        request.setTelegramUserId(userId);
        request.setPaymentMethod(method);
        request.setStatus(PremiumPaymentRequest.Status.OPEN);
        return Optional.of(repo.save(request));
    }

    @Transactional
    public Optional<PremiumPaymentRequest> submit(long userId, long id) {
        var user = users.lockForPayment(userId).orElseThrow();
        if (pending(userId)) return Optional.empty();
        var current = repo.findFirstByTelegramUserIdOrderByIdDesc(userId)
                .filter(row -> row.getStatus() == PremiumPaymentRequest.Status.OPEN)
                .filter(row -> user.getPremiumActivatedAt() == null || row.getCreatedAt().isAfter(user.getPremiumActivatedAt()));
        if (current.isEmpty() || current.get().getId() != id) return Optional.empty();
        var request = current.get();
        request.setStatus(PremiumPaymentRequest.Status.PENDING);
        return Optional.of(repo.save(request));
    }

    @Transactional public Optional<Long> approve(Long requestId) {
        PremiumPaymentRequest request = repo.lockRequest(requestId).orElse(null);
        if (request == null || request.getStatus() != PremiumPaymentRequest.Status.PENDING) return Optional.empty();
        UserFilter user = users.lockForPayment(request.getTelegramUserId()).orElse(null);
        if (user == null) return Optional.empty();
        request.setStatus(PremiumPaymentRequest.Status.APPROVED); request.setProcessedAt(Instant.now()); repo.save(request);
        premium.activate(user, 30); return Optional.of(user.getTelegramUserId());
    }
    @Transactional public Optional<Long> reject(Long requestId) {
        PremiumPaymentRequest request = repo.lockRequest(requestId).orElse(null);
        if (request == null || request.getStatus() != PremiumPaymentRequest.Status.PENDING) return Optional.empty();
        request.setStatus(PremiumPaymentRequest.Status.REJECTED); request.setProcessedAt(Instant.now()); repo.save(request);
        return Optional.of(request.getTelegramUserId());
    }
    public List<PremiumPaymentRequest> pendingRequests() {
        return repo.findByStatusOrderByCreatedAtAsc(PremiumPaymentRequest.Status.PENDING);
    }
    public List<PremiumPaymentRequest> recentRequests() {
        return repo.findTop20ByStatusNotOrderByIdDesc(PremiumPaymentRequest.Status.OPEN);
    }
}
