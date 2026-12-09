package edu.campus.complaints.security;

import edu.campus.complaints.repo.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Accounts created by an admin with a temporary password must change it before using any
 * other API. Also blocks sessions of accounts that were disabled after signing in.
 */
public class PasswordChangeFilter extends OncePerRequestFilter {
    private final UserRepository users;

    public PasswordChangeFilter(UserRepository users) { this.users = users; }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        String path = req.getRequestURI();
        if (auth != null && auth.getPrincipal() instanceof AppUser u && path.startsWith("/api/")
                && !path.startsWith("/api/auth/") && !path.startsWith("/api/public/")) {
            var user = users.findById(u.id()).orElse(null);
            if (user == null || !user.enabled) {
                req.getSession().invalidate();
                SecurityContextHolder.clearContext();
                write(res, 401, "UNAUTHENTICATED", "Your session has ended. Please sign in again.");
                return;
            }
            if (user.mustChangePassword && !path.equals("/api/me/password")) {
                write(res, 403, "PASSWORD_CHANGE_REQUIRED", "Please set a new password before continuing.");
                return;
            }
        }
        chain.doFilter(req, res);
    }

    static void write(HttpServletResponse res, int status, String code, String message) throws IOException {
        res.setStatus(status);
        res.setContentType("application/json");
        res.getWriter().write("{\"error\":\"" + code + "\",\"message\":\"" + message + "\"}");
    }
}
