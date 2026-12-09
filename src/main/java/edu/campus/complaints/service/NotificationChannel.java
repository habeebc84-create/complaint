package edu.campus.complaints.service;

/**
 * Delivery channel for notifications. In-app delivery is built in; email/SMS channels can be
 * added later as extra beans implementing this interface (each is called for every event).
 */
public interface NotificationChannel {
    void deliver(Long userId, String type, String title, String message, Long complaintId);
}
