package edu.campus.complaints.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "complaints")
public class Complaint {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    @Column(name = "complaint_code", nullable = false, unique = true, length = 20)
    public String code;
    @Column(name = "student_id", nullable = false)
    public Long studentId;
    @Column(nullable = false, length = 150)
    public String title;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 30)
    public Category category;
    @Column(nullable = false, columnDefinition = "TEXT")
    public String description;
    @Column(nullable = false, length = 150)
    public String location;
    @Column(name = "suggested_department_id")
    public Long suggestedDepartmentId;
    @Column(name = "department_id")
    public Long departmentId;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 10)
    public Priority priority = Priority.MEDIUM;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 15)
    public Status status = Status.PENDING;
    @Column(nullable = false)
    public boolean anonymous;
    @Column(name = "resolution_notes", columnDefinition = "TEXT")
    public String resolutionNotes;
    @Column(name = "reviewed_at") public Instant reviewedAt;
    @Column(name = "assigned_at") public Instant assignedAt;
    @Column(name = "started_at") public Instant startedAt;
    @Column(name = "resolved_at") public Instant resolvedAt;
    @Column(name = "due_at", nullable = false) public Instant dueAt;
    @Column(nullable = false) public boolean demo;
    @Version public long version;
    @Column(name = "created_at", nullable = false, updatable = false)
    public Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    public Instant updatedAt;

    @PrePersist void onCreate() {
        if (createdAt == null) createdAt = Instant.now();
        updatedAt = Instant.now();
    }
    @PreUpdate void onUpdate() { updatedAt = Instant.now(); }

    /** Overdue = not resolved and past its SLA due time. */
    public boolean isOverdue(Instant now) {
        return status != Status.RESOLVED && dueAt != null && now.isAfter(dueAt);
    }
}
