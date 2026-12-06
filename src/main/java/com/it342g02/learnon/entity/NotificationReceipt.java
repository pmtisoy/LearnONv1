package com.it342g02.learnon.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "notification_receipts", uniqueConstraints = @UniqueConstraint(
        name = "uk_notification_receipt", columnNames = {"user_id", "event_key"}))
public class NotificationReceipt {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;
    @Column(name = "event_key", nullable = false, length = 200)
    private String eventKey;
    @Column(nullable = false)
    private Instant readAt;
    protected NotificationReceipt() {}
    public NotificationReceipt(User user, String eventKey) {
        this.user = user; this.eventKey = eventKey; this.readAt = Instant.now();
    }
    public String getEventKey() { return eventKey; }
}
