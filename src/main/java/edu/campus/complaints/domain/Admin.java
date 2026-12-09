package edu.campus.complaints.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "admins")
public class Admin {
    @Id @Column(name = "user_id")
    public Long userId;
    @Column(length = 120)
    public String title;
    @Column(name = "created_at", nullable = false, updatable = false)
    public Instant createdAt;

    @PrePersist void onCreate() { createdAt = Instant.now(); }
}
