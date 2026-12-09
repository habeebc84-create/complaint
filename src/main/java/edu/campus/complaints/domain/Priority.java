package edu.campus.complaints.domain;

/** Priority with its service-level target (hours until a complaint is overdue). */
public enum Priority {
    LOW(168), MEDIUM(96), HIGH(48), CRITICAL(24);

    private final int slaHours;

    Priority(int slaHours) { this.slaHours = slaHours; }

    public int slaHours() { return slaHours; }
}
