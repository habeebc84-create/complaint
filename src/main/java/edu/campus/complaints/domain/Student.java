package edu.campus.complaints.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "students")
public class Student {
    @Id @Column(name = "user_id")
    public Long userId;
    @Column(name = "register_number", nullable = false, unique = true, length = 30)
    public String registerNumber;
    @Column(name = "academic_department", nullable = false, length = 120)
    public String academicDepartment;
    @Column(name = "created_at", nullable = false, updatable = false)
    public Instant createdAt;

    @PrePersist void onCreate() { createdAt = Instant.now(); }
}
