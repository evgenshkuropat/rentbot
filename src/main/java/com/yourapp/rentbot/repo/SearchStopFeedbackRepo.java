package com.yourapp.rentbot.repo;

import com.yourapp.rentbot.domain.SearchStopFeedback;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.Instant;

public interface SearchStopFeedbackRepo extends JpaRepository<SearchStopFeedback, Long> {
    @Modifying
    @Query("update SearchStopFeedback f set f.reason = :reason, f.answeredAt = :now where f.id = :id and f.telegramUserId = :userId and f.reason is null")
    int answer(@Param("id") Long id, @Param("userId") Long userId, @Param("reason") String reason, @Param("now") Instant now);
    long countByReasonAndCreatedAtAfter(String reason, Instant cutoff);
    long countByReasonIsNullAndCreatedAtAfter(Instant cutoff);
    long countByCreatedAtAfter(Instant cutoff);
}
