package edu.campus.complaints.security;

import edu.campus.complaints.repo.StudentRepository;
import edu.campus.complaints.repo.UserRepository;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/** Students may sign in with email or register number; staff sign in with email. */
@Service
public class AppUserDetailsService implements UserDetailsService {
    private final UserRepository users;
    private final StudentRepository students;

    private final boolean demoMode;

    public AppUserDetailsService(UserRepository users, StudentRepository students, Environment environment) {
        this.users = users;
        this.students = students;
        this.demoMode = environment.acceptsProfiles(Profiles.of("demo"));
    }

    @Override
    public UserDetails loadUserByUsername(String identifier) {
        String id = identifier == null ? "" : identifier.trim();
        var user = id.contains("@")
                ? users.findByEmailIgnoreCase(id)
                : students.findByRegisterNumberIgnoreCase(id).flatMap(s -> users.findById(s.userId));
        return user.filter(u -> demoMode || !u.demo).map(AppUser::new).orElseThrow(() -> new UsernameNotFoundException("not found"));
    }
}
