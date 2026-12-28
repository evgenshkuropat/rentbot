package com.yourapp.rentbot.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "premium_star_invoices", indexes = @Index(name = "idx_star_paid_at", columnList = "paid_at"))
public class StarInvoice {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private String payload;
    @Column(nullable = false)
    private Long telegramUserId;
    @Column(nullable = false)
    private int stars;
    @Column(nullable = false)
    private Instant createdAt;
    @Column(name = "paid_at")
    private Instant paidAt;
    @Column(unique = true, length = 512)
    private String chargeId;

    protected StarInvoice() {}

    public StarInvoice(Long userId, int stars, Instant createdAt) {
        this.telegramUserId = userId;
        this.stars = stars;
        this.createdAt = createdAt;
    }

    public String getPayload() { return payload; }
    public Long getTelegramUserId() { return telegramUserId; }
    public int getStars() { return stars; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getPaidAt() { return paidAt; }
    public String getChargeId() { return chargeId; }

    public void paid(String chargeId, Instant now) {
        this.chargeId = chargeId;
        this.paidAt = now;
    }
}
