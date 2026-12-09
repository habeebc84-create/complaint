package edu.campus.complaints.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "users")
public class User {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    @Column(nullable = false, unique = true, length = 190)
    public String email;
    @Column(name = "password_hash", nullable = false, length = 100)
    public String passwordHash;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20)
    public Role role;
    @Column(name = "full_name", nullable = false, length = 120)
    public String fullName;
    @Column(length = 20)
    public String phone;
    @Column(name = "department_id")
    public Long departmentId;
    @Column(nullable = false)
    public boolean enabled = true;
    @Column(nullable = false)
    public boolean demo;
    @Column(name = "must_change_password", nullable = false)
    public boolean mustChangePassword;
    @Column(name = "last_login_at")
    public Instant lastLoginAt;
    @Column(name = "created_at", nullable = false, updatable = false)
    public Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    public Instant updatedAt;

    @PrePersist void onCreate() { createdAt = updatedAt = Instant.now(); }
    @PreUpdate void onUpdate() { updatedAt = Instant.now(); }
}
