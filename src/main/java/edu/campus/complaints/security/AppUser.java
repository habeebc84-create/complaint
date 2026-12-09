package edu.campus.complaints.security;

import edu.campus.complaints.domain.Role;
import edu.campus.complaints.domain.User;
import java.io.Serial;
import java.io.Serializable;
import java.util.Collection;
import java.util.List;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/** Authenticated principal kept in the HTTP session (no password hash after login). */
public class AppUser implements UserDetails, Serializable {
    @Serial private static final long serialVersionUID = 1L;

    private final Long id;
    private final String email;
    private String passwordHash;
    private final Role role;
    private final Long departmentId;
    private final boolean enabled;

    public AppUser(User u) {
        this.id = u.id;
        this.email = u.email;
        this.passwordHash = u.passwordHash;
        this.role = u.role;
        this.departmentId = u.departmentId;
        this.enabled = u.enabled;
    }

    public Long id() { return id; }
    public Role role() { return role; }
    public Long departmentId() { return departmentId; }

    @Override public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }
    @Override public String getPassword() { return passwordHash; }
    @Override public String getUsername() { return email; }
    @Override public boolean isEnabled() { return enabled; }

    public void eraseCredentials() { passwordHash = null; }
}
