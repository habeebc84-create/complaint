-- Digital Campus Complaint Tracking and Resolution System
-- V1: core relational schema (MySQL 8.0+ / MariaDB 10.6+, InnoDB, utf8mb4)

CREATE TABLE departments (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    name         VARCHAR(120) NOT NULL,
    code         VARCHAR(20)  NOT NULL,
    description  VARCHAR(500) NULL,
    contact_email VARCHAR(190) NULL,
    active       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at   TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at   TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_departments_name UNIQUE (name),
    CONSTRAINT uk_departments_code UNIQUE (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE users (
    id                    BIGINT       NOT NULL AUTO_INCREMENT,
    email                 VARCHAR(190) NOT NULL,
    password_hash         VARCHAR(100) NOT NULL,
    role                  VARCHAR(20)  NOT NULL,
    full_name             VARCHAR(120) NOT NULL,
    phone                 VARCHAR(20)  NULL,
    department_id         BIGINT       NULL COMMENT 'set for DEPARTMENT staff accounts only',
    enabled               BOOLEAN      NOT NULL DEFAULT TRUE,
    must_change_password  BOOLEAN      NOT NULL DEFAULT FALSE,
    last_login_at         TIMESTAMP(6) NULL,
    created_at            TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at            TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_users_email UNIQUE (email),
    CONSTRAINT ck_users_role CHECK (role IN ('STUDENT','ADMIN','DEPARTMENT')),
    CONSTRAINT fk_users_department FOREIGN KEY (department_id) REFERENCES departments (id),
    INDEX ix_users_role (role)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE students (
    user_id          BIGINT       NOT NULL,
    register_number  VARCHAR(30)  NOT NULL,
    academic_department VARCHAR(120) NOT NULL,
    created_at       TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (user_id),
    CONSTRAINT uk_students_register UNIQUE (register_number),
    CONSTRAINT fk_students_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE admins (
    user_id      BIGINT       NOT NULL,
    title        VARCHAR(120) NULL,
    created_at   TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (user_id),
    CONSTRAINT fk_admins_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Per-year counter used to issue CMP-YYYY-00001 style IDs inside a locked transaction.
CREATE TABLE complaint_sequences (
    seq_year    INT    NOT NULL,
    counter_value  BIGINT NOT NULL,
    PRIMARY KEY (seq_year)
) ENGINE=InnoDB;

CREATE TABLE complaints (
    id                BIGINT        NOT NULL AUTO_INCREMENT,
    complaint_code    VARCHAR(20)   NOT NULL,
    student_id        BIGINT        NOT NULL,
    title             VARCHAR(150)  NOT NULL,
    category          VARCHAR(30)   NOT NULL,
    description       TEXT          NOT NULL,
    location          VARCHAR(150)  NOT NULL,
    suggested_department_id BIGINT  NULL,
    department_id     BIGINT        NULL,
    priority          VARCHAR(10)   NOT NULL DEFAULT 'MEDIUM',
    status            VARCHAR(15)   NOT NULL DEFAULT 'PENDING',
    anonymous         BOOLEAN       NOT NULL DEFAULT FALSE,
    resolution_notes  TEXT          NULL,
    reviewed_at       TIMESTAMP(6)  NULL,
    assigned_at       TIMESTAMP(6)  NULL,
    started_at        TIMESTAMP(6)  NULL,
    resolved_at       TIMESTAMP(6)  NULL,
    due_at            TIMESTAMP(6)  NOT NULL,
    demo              BOOLEAN       NOT NULL DEFAULT FALSE,
    version           BIGINT        NOT NULL DEFAULT 0,
    created_at        TIMESTAMP(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at        TIMESTAMP(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_complaints_code UNIQUE (complaint_code),
    CONSTRAINT ck_complaints_category CHECK (category IN ('CLASSROOM','LABORATORY','HOSTEL','LIBRARY','INTERNET_WIFI','ELECTRICAL','WATER_SUPPLY','SANITATION','TRANSPORTATION','INFRASTRUCTURE','OTHER')),
    CONSTRAINT ck_complaints_priority CHECK (priority IN ('LOW','MEDIUM','HIGH','CRITICAL')),
    CONSTRAINT ck_complaints_status CHECK (status IN ('PENDING','IN_PROGRESS','RESOLVED')),
    CONSTRAINT fk_complaints_student FOREIGN KEY (student_id) REFERENCES users (id),
    CONSTRAINT fk_complaints_department FOREIGN KEY (department_id) REFERENCES departments (id),
    CONSTRAINT fk_complaints_suggested_department FOREIGN KEY (suggested_department_id) REFERENCES departments (id),
    INDEX ix_complaints_student (student_id, created_at),
    INDEX ix_complaints_department_status (department_id, status),
    INDEX ix_complaints_status (status),
    INDEX ix_complaints_category (category),
    INDEX ix_complaints_priority (priority),
    INDEX ix_complaints_created (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE complaint_assignments (
    id             BIGINT       NOT NULL AUTO_INCREMENT,
    complaint_id   BIGINT       NOT NULL,
    department_id  BIGINT       NOT NULL,
    assigned_by    BIGINT       NOT NULL,
    note           VARCHAR(500) NULL,
    active         BOOLEAN      NOT NULL DEFAULT TRUE,
    assigned_at    TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_assign_complaint FOREIGN KEY (complaint_id) REFERENCES complaints (id) ON DELETE CASCADE,
    CONSTRAINT fk_assign_department FOREIGN KEY (department_id) REFERENCES departments (id),
    CONSTRAINT fk_assign_by FOREIGN KEY (assigned_by) REFERENCES users (id),
    INDEX ix_assign_complaint (complaint_id),
    INDEX ix_assign_department (department_id, active)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE complaint_status_history (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    complaint_id  BIGINT       NOT NULL,
    event_type    VARCHAR(30)  NOT NULL,
    from_status   VARCHAR(15)  NULL,
    to_status     VARCHAR(15)  NULL,
    message       VARCHAR(1000) NULL,
    actor_id      BIGINT       NULL,
    actor_role    VARCHAR(20)  NULL,
    created_at    TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT ck_history_event CHECK (event_type IN ('SUBMITTED','REVIEWED','PRIORITY_CHANGED','ASSIGNED','STATUS_CHANGED','NOTE_ADDED','EVIDENCE_ADDED','RESOLVED','REOPENED','FEEDBACK')),
    CONSTRAINT fk_history_complaint FOREIGN KEY (complaint_id) REFERENCES complaints (id) ON DELETE CASCADE,
    CONSTRAINT fk_history_actor FOREIGN KEY (actor_id) REFERENCES users (id),
    INDEX ix_history_complaint (complaint_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE complaint_attachments (
    id             BIGINT       NOT NULL AUTO_INCREMENT,
    complaint_id   BIGINT       NOT NULL,
    uploaded_by    BIGINT       NOT NULL,
    kind           VARCHAR(20)  NOT NULL,
    original_name  VARCHAR(200) NOT NULL,
    stored_name    VARCHAR(64)  NOT NULL,
    content_type   VARCHAR(100) NOT NULL,
    size_bytes     BIGINT       NOT NULL,
    data           LONGBLOB     NOT NULL,
    created_at     TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_attachments_stored UNIQUE (stored_name),
    CONSTRAINT ck_attachments_kind CHECK (kind IN ('EVIDENCE','RESOLUTION')),
    CONSTRAINT ck_attachments_size CHECK (size_bytes > 0),
    CONSTRAINT fk_attach_complaint FOREIGN KEY (complaint_id) REFERENCES complaints (id) ON DELETE CASCADE,
    CONSTRAINT fk_attach_user FOREIGN KEY (uploaded_by) REFERENCES users (id),
    INDEX ix_attach_complaint (complaint_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE notifications (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    user_id       BIGINT       NOT NULL,
    type          VARCHAR(30)  NOT NULL,
    title         VARCHAR(150) NOT NULL,
    message       VARCHAR(500) NOT NULL,
    complaint_id  BIGINT       NULL,
    read_at       TIMESTAMP(6) NULL,
    created_at    TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_notif_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_notif_complaint FOREIGN KEY (complaint_id) REFERENCES complaints (id) ON DELETE CASCADE,
    INDEX ix_notif_user_read (user_id, read_at),
    INDEX ix_notif_user_created (user_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE feedback (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    complaint_id  BIGINT       NOT NULL,
    student_id    BIGINT       NOT NULL,
    rating        INT          NOT NULL,
    comment       VARCHAR(1000) NULL,
    created_at    TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_feedback_complaint UNIQUE (complaint_id),
    CONSTRAINT ck_feedback_rating CHECK (rating BETWEEN 1 AND 5),
    CONSTRAINT fk_feedback_complaint FOREIGN KEY (complaint_id) REFERENCES complaints (id) ON DELETE CASCADE,
    CONSTRAINT fk_feedback_student FOREIGN KEY (student_id) REFERENCES users (id),
    INDEX ix_feedback_created (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
