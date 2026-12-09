package edu.campus.complaints.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "complaint_assignments")
public class ComplaintAssignment {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    @Column(name = "complaint_id", nullable = false) public Long complaintId;
    @Column(name = "department_id", nullable = false) public Long departmentId;
    @Column(name = "assigned_by", nullable = false) public Long assignedBy;
    @Column(length = 500) public String note;
    @Column(nullable = false) public boolean active = true;
    @Column(name = "assigned_at", nullable = false) public Instant assignedAt;

    @PrePersist void onCreate() { if (assignedAt == null) assignedAt = Instant.now(); }
}
