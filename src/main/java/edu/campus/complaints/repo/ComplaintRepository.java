package edu.campus.complaints.repo;

import edu.campus.complaints.domain.Complaint;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ComplaintRepository extends JpaRepository<Complaint, Long> {
    Optional<Complaint> findByCodeIgnoreCase(String code);
}
