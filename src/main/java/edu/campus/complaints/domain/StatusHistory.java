package edu.campus.complaints.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "complaint_status_history")
public class StatusHistory {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    @Column(name = "complaint_id", nullable = false) public Long complaintId;
    @Enumerated(EnumType.STRING) @Column(name = "event_type", nullable = false, length = 30)
    public EventType eventType;
    @Enumerated(EnumType.STRING) @Column(name = "from_status", length = 15) public Status fromStatus;
    @Enumerated(EnumType.STRING) @Column(name = "to_status", length = 15) public Status toStatus;
    @Column(length = 1000) public String message;
    @Column(name = "actor_id") public Long actorId;
    @Enumerated(EnumType.STRING) @Column(name = "actor_role", length = 20) public Role actorRole;
    @Column(name = "created_at", nullable = false) public Instant createdAt;

    @PrePersist void onCreate() { if (createdAt == null) createdAt = Instant.now(); }
}
