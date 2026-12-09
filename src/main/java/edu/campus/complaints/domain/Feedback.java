package edu.campus.complaints.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "feedback")
public class Feedback {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    @Column(name = "complaint_id", nullable = false, unique = true) public Long complaintId;
    @Column(name = "student_id", nullable = false) public Long studentId;
    @Column(nullable = false) public int rating;
    @Column(length = 1000) public String comment;
    @Column(name = "created_at", nullable = false) public Instant createdAt;

    @PrePersist void onCreate() { if (createdAt == null) createdAt = Instant.now(); }
}
