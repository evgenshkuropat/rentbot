package com.yourapp.rentbot.repo;

import com.yourapp.rentbot.domain.PremiumPaymentRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface PremiumPaymentRequestRepo extends JpaRepository<PremiumPaymentRequest, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select p from PremiumPaymentRequest p where p.id = ?1")
    Optional<PremiumPaymentRequest> lockRequest(Long id);

    Optional<PremiumPaymentRequest> findFirstByTelegramUserIdOrderByIdDesc(Long userId);
    Optional<PremiumPaymentRequest> findFirstByTelegramUserIdAndStatusOrderByIdDesc(Long userId, PremiumPaymentRequest.Status status);
    List<PremiumPaymentRequest> findByStatusOrderByCreatedAtAsc(PremiumPaymentRequest.Status status);
    List<PremiumPaymentRequest> findTop20ByStatusNotOrderByIdDesc(PremiumPaymentRequest.Status excluded);
}
