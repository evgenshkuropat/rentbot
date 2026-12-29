package com.yourapp.rentbot.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "search_stop_feedback", indexes = {
        @Index(name = "idx_stop_feedback_time", columnList = "created_at"),
        @Index(name = "idx_stop_feedback_user_id", columnList = "telegram_user_id,id")
})
public class SearchStopFeedback {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "telegram_user_id", nullable = false) private Long telegramUserId;
    @Column(name = "created_at", nullable = false) private Instant createdAt = Instant.now();
    @Column(name = "answered_at") private Instant answeredAt;
    @Column(length = 24) private String reason;
    protected SearchStopFeedback() { }
    public SearchStopFeedback(Long userId) { this.telegramUserId = userId; }
    public Long getId() { return id; }
}
