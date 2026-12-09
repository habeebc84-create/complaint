package edu.campus.complaints.service;

import edu.campus.complaints.domain.Role;
import edu.campus.complaints.repo.UserRepository;
import java.util.Collection;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class NotificationService {
    private final List<NotificationChannel> channels;
    private final UserRepository users;

    public NotificationService(List<NotificationChannel> channels, UserRepository users) {
        this.channels = channels;
        this.users = users;
    }

    public void notifyUser(Long userId, String type, String title, String message, Long complaintId) {
        for (NotificationChannel c : channels) c.deliver(userId, type, title, message, complaintId);
    }

    public void notifyUsers(Collection<Long> userIds, String type, String title, String message, Long complaintId) {
        userIds.forEach(id -> notifyUser(id, type, title, message, complaintId));
    }

    public void notifyAdmins(String type, String title, String message, Long complaintId) {
        users.findByRoleAndEnabledTrue(Role.ADMIN).forEach(u -> notifyUser(u.id, type, title, message, complaintId));
    }

    public void notifyDepartment(Long departmentId, String type, String title, String message, Long complaintId) {
        users.findByRoleAndDepartmentIdAndEnabledTrue(Role.DEPARTMENT, departmentId)
                .forEach(u -> notifyUser(u.id, type, title, message, complaintId));
    }
}
