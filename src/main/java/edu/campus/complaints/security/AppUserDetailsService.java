package edu.campus.complaints.security;

import edu.campus.complaints.repo.StudentRepository;
import edu.campus.complaints.repo.UserRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/** Students may sign in with email or register number; staff sign in with email. */
@Service
public class AppUserDetailsService implements UserDetailsService {
    private final UserRepository users;
    private final StudentRepository students;

    public AppUserDetailsService(UserRepository users, StudentRepository students) {
        this.users = users;
        this.students = students;
    }

    @Override
    public UserDetails loadUserByUsername(String identifier) {
        String id = identifier == null ? "" : identifier.trim();
        var user = id.contains("@")
                ? users.findByEmailIgnoreCase(id)
                : students.findByRegisterNumberIgnoreCase(id).flatMap(s -> users.findById(s.userId));
        return user.map(AppUser::new).orElseThrow(() -> new UsernameNotFoundException("not found"));
    }
}
