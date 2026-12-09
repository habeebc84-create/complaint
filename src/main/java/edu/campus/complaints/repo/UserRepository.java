package edu.campus.complaints.repo;

import edu.campus.complaints.domain.Role;
import edu.campus.complaints.domain.User;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmailIgnoreCase(String email);
    boolean existsByEmailIgnoreCase(String email);
    boolean existsByRoleAndDemoFalse(Role role);
    List<User> findByRoleAndDepartmentIdAndEnabledTrue(Role role, Long departmentId);
    List<User> findByRoleAndEnabledTrue(Role role);
    List<User> findByRoleAndDepartmentIdOrderByFullName(Role role, Long departmentId);
}
