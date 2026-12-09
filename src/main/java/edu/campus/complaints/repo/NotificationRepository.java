package edu.campus.complaints.repo;

import edu.campus.complaints.domain.Notification;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface NotificationRepository extends JpaRepository<Notification, Long> {
    List<Notification> findByUserIdOrderByCreatedAtDescIdDesc(Long userId, Pageable page);
    long countByUserIdAndReadAtIsNull(Long userId);

    @Modifying
    @Query("update Notification n set n.readAt = ?2 where n.userId = ?1 and n.readAt is null")
    int markAllRead(Long userId, Instant at);

    @Modifying
    @Query("update Notification n set n.readAt = ?3 where n.id = ?2 and n.userId = ?1 and n.readAt is null")
    int markRead(Long userId, Long id, Instant at);
}
