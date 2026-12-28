package com.yourapp.rentbot.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(
        name = "sent_log",
        indexes = {
                @Index(name = "idx_sent_log_sent_at", columnList = "sent_at"),
                @Index(name = "idx_sent_log_user_sent_at", columnList = "telegram_user_id, sent_at"),
                @Index(name = "idx_sent_log_user_flat_time", columnList = "telegram_user_id, flat_fingerprint, sent_at"),
                @Index(name = "idx_sent_log_pending_until", columnList = "pending_until")
        },
        uniqueConstraints = @UniqueConstraint(
                name = "uk_sent_user_listing",
                columnNames = {"telegram_user_id", "listing_key"}
        )
)
public class SentLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name="telegram_user_id", nullable = false)
    private Long telegramUserId;

    // уникальный ключ объявления (пока строка; позже будет URL/ID)
    @Column(name="listing_key", nullable = false, length = 512)
    private String listingKey;

    @Column(name="flat_fingerprint", length=64)
    private String flatFingerprint;

    public String getFlatFingerprint() { return flatFingerprint; }
    public void setFlatFingerprint(String flatFingerprint) { this.flatFingerprint = flatFingerprint; }

    @Column(name="sent_at", nullable = false)
    private Instant sentAt = Instant.now();

    // Null for confirmed deliveries, including all records written before reservations.
    @Column(name="pending_until")
    private Instant pendingUntil;

    public Instant getPendingUntil() { return pendingUntil; }
    public void setPendingUntil(Instant pendingUntil) { this.pendingUntil = pendingUntil; }

    public Long getId() { return id; }

    public Long getTelegramUserId() { return telegramUserId; }
    public void setTelegramUserId(Long telegramUserId) { this.telegramUserId = telegramUserId; }

    public String getListingKey() { return listingKey; }
    public void setListingKey(String listingKey) { this.listingKey = listingKey; }

    public Instant getSentAt() { return sentAt; }
    public void setSentAt(Instant sentAt) { this.sentAt = sentAt; }
}
