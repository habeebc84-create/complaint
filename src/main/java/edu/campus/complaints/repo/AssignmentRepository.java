package edu.campus.complaints.repo;

import edu.campus.complaints.domain.ComplaintAssignment;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface AssignmentRepository extends JpaRepository<ComplaintAssignment, Long> {
    List<ComplaintAssignment> findByComplaintIdOrderByAssignedAtAsc(Long complaintId);

    @Modifying
    @Query("update ComplaintAssignment a set a.active = false where a.complaintId = ?1 and a.active = true")
    int deactivateAll(Long complaintId);
}
