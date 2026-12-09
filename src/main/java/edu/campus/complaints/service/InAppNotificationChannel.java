package edu.campus.complaints.service;

import edu.campus.complaints.domain.Notification;
import edu.campus.complaints.repo.NotificationRepository;
import org.springframework.stereotype.Component;

@Component
public class InAppNotificationChannel implements NotificationChannel {
    private final NotificationRepository repo;

    public InAppNotificationChannel(NotificationRepository repo) { this.repo = repo; }

    @Override
    public void deliver(Long userId, String type, String title, String message, Long complaintId) {
        Notification n = new Notification();
        n.userId = userId;
        n.type = type;
        n.title = truncate(title, 150);
        n.message = truncate(message, 500);
        n.complaintId = complaintId;
        repo.save(n);
    }

    static String truncate(String s, int max) { return s.length() <= max ? s : s.substring(0, max - 1) + "…"; }
}
