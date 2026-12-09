package edu.campus.complaints.domain;

/** Lifecycle: PENDING -> IN_PROGRESS -> RESOLVED (admins may reopen RESOLVED -> IN_PROGRESS). */
public enum Status {
    PENDING, IN_PROGRESS, RESOLVED;

    public boolean canMoveTo(Status next, Role actor) {
        if (this == PENDING && next == IN_PROGRESS) return true;
        if (this == IN_PROGRESS && next == RESOLVED) return true;
        return this == RESOLVED && next == IN_PROGRESS && actor == Role.ADMIN;
    }
}
