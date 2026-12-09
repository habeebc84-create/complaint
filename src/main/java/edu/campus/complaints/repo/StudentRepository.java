package edu.campus.complaints.repo;

import edu.campus.complaints.domain.Student;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StudentRepository extends JpaRepository<Student, Long> {
    Optional<Student> findByRegisterNumberIgnoreCase(String registerNumber);
    boolean existsByRegisterNumberIgnoreCase(String registerNumber);
}
