package edu.campus.complaints.repo;

import edu.campus.complaints.domain.StatusHistory;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HistoryRepository extends JpaRepository<StatusHistory, Long> {
    List<StatusHistory> findByComplaintIdOrderByCreatedAtAscIdAsc(Long complaintId);
}
