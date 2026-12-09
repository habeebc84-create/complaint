package edu.campus.complaints.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "notifications")
public class Notification {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    @Column(name = "user_id", nullable = false) public Long userId;
    @Column(nullable = false, length = 30) public String type;
    @Column(nullable = false, length = 150) public String title;
    @Column(nullable = false, length = 500) public String message;
    @Column(name = "complaint_id") public Long complaintId;
    @Column(name = "read_at") public Instant readAt;
    @Column(name = "created_at", nullable = false) public Instant createdAt;

    @PrePersist void onCreate() { if (createdAt == null) createdAt = Instant.now(); }
}
