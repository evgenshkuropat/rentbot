package com.yourapp.rentbot.repo;

import com.yourapp.rentbot.domain.StarInvoice;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import java.util.List;
import java.util.Optional;

public interface StarInvoiceRepo extends JpaRepository<StarInvoice, String> {
    record PaidTotals(long payments, long buyers, long stars) {}

    @org.springframework.data.jpa.repository.Query("""
            select count(i), count(distinct i.telegramUserId), coalesce(sum(i.stars), 0L)
            from StarInvoice i where i.paidAt >= :cutoff
            """)
    PaidTotals paidSince(@org.springframework.data.repository.query.Param("cutoff") java.time.Instant cutoff);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<StarInvoice> findByPayload(String payload);
    List<StarInvoice> findTop10ByPaidAtIsNotNullOrderByPaidAtDesc();
}
