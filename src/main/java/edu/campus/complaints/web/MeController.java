package edu.campus.complaints.web;

import edu.campus.complaints.repo.ComplaintRepository;
import edu.campus.complaints.repo.NotificationRepository;
import edu.campus.complaints.security.CurrentUser;
import edu.campus.complaints.service.AccountService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** Endpoints shared by every signed-in role: profile, password, notifications. */
@RestController
@RequestMapping("/api")
public class MeController {
    private final AccountService accounts;
    private final NotificationRepository notifications;
    private final ComplaintRepository complaints;

    public MeController(AccountService accounts, NotificationRepository notifications, ComplaintRepository complaints) {
        this.accounts = accounts;
        this.notifications = notifications;
        this.complaints = complaints;
    }

    public record ProfileUpdate(@NotBlank @Size(min = 2, max = 120) String fullName,
                                @Pattern(regexp = "^$|^\\+?[0-9 ]{10,15}$", message = "Enter a valid phone number") String phone,
                                @Size(max = 120) String academicDepartment) {}

    public record PasswordChange(@NotBlank @Size(max = 200) String currentPassword, @NotBlank @Size(max = 200) String newPassword) {}

    @PutMapping("/me/profile")
    public Map<String, String> profile(@Valid @RequestBody ProfileUpdate p) {
        accounts.updateProfile(CurrentUser.get().id(), p.fullName(), p.phone(), p.academicDepartment());
        return Map.of("message", "Profile updated");
    }

    @PostMapping("/me/password")
    public Map<String, String> password(@Valid @RequestBody PasswordChange p) {
        accounts.changePassword(CurrentUser.get().id(), p.currentPassword(), p.newPassword());
        return Map.of("message", "Password changed");
    }

    public record NotificationView(Long id, String type, String title, String message, Long complaintId,
                                   String complaintCode, boolean read, Instant createdAt) {}

    @GetMapping("/notifications")
    public Map<String, Object> list(@RequestParam(defaultValue = "50") int limit) {
        Long uid = CurrentUser.get().id();
        List<NotificationView> items = notifications.findByUserIdOrderByCreatedAtDescIdDesc(uid, PageRequest.of(0, Math.max(1, Math.min(limit, 100))))
                .stream().map(n -> new NotificationView(n.id, n.type, n.title, n.message, n.complaintId,
                        n.complaintId == null ? null : complaints.findById(n.complaintId).map(c -> c.code).orElse(null),
                        n.readAt != null, n.createdAt)).toList();
        return Map.of("items", items, "unread", notifications.countByUserIdAndReadAtIsNull(uid));
    }

    @GetMapping("/notifications/unread-count")
    public Map<String, Long> unread() {
        return Map.of("unread", notifications.countByUserIdAndReadAtIsNull(CurrentUser.get().id()));
    }

    @PostMapping("/notifications/{id}/read")
    @Transactional
    public Map<String, Object> read(@PathVariable Long id) {
        notifications.markRead(CurrentUser.get().id(), id, Instant.now());
        return Map.of("ok", true);
    }

    @PostMapping("/notifications/read-all")
    @Transactional
    public Map<String, Object> readAll() {
        int n = notifications.markAllRead(CurrentUser.get().id(), Instant.now());
        return Map.of("updated", n);
    }
}
