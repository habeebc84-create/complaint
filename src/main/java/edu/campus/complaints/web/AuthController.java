package edu.campus.complaints.web;

import edu.campus.complaints.domain.Role;
import edu.campus.complaints.repo.StudentRepository;
import edu.campus.complaints.repo.UserRepository;
import edu.campus.complaints.security.AppUser;
import edu.campus.complaints.security.LoginThrottle;
import edu.campus.complaints.service.AccountService;
import edu.campus.complaints.web.error.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthenticationManager authManager;
    private final SecurityContextRepository contextRepo;
    private final LoginThrottle throttle;
    private final AccountService accounts;
    private final UserRepository users;
    private final StudentRepository students;

    public AuthController(AuthenticationManager authManager, SecurityContextRepository contextRepo, LoginThrottle throttle,
                          AccountService accounts, UserRepository users, StudentRepository students) {
        this.authManager = authManager;
        this.contextRepo = contextRepo;
        this.throttle = throttle;
        this.accounts = accounts;
        this.users = users;
        this.students = students;
    }

    public record LoginRequest(@NotBlank @Size(max = 190) String identifier, @NotBlank @Size(max = 200) String password,
                               @NotNull Role portal) {}

    public record RegisterRequest(
            @NotBlank @Size(min = 2, max = 120) String fullName,
            @NotBlank @Pattern(regexp = "^[A-Za-z0-9/-]{4,30}$", message = "Use 4–30 letters, digits, / or -") String registerNumber,
            @NotBlank @Size(max = 120) String department,
            @NotBlank @Email @Size(max = 190) String email,
            @NotBlank @Pattern(regexp = "^\\+?[0-9 ]{10,15}$", message = "Enter a valid phone number") String phone,
            @NotBlank @Size(max = 200) String password,
            @NotBlank @Size(max = 200) String confirmPassword) {}

    /** Touching this endpoint makes Spring Security issue the XSRF-TOKEN cookie. */
    @GetMapping("/csrf")
    public Map<String, String> csrf(CsrfToken token) {
        return Map.of("headerName", token.getHeaderName(), "token", token.getToken());
    }

    @PostMapping("/login")
    public Map<String, Object> login(@Valid @RequestBody LoginRequest req, HttpServletRequest request, HttpServletResponse response) {
        String ip = request.getRemoteAddr();
        if (throttle.isBlocked(req.identifier(), ip)) {
            throw ApiException.tooMany("Too many sign-in attempts. Please wait 15 minutes and try again.");
        }
        Authentication auth;
        try {
            auth = authManager.authenticate(new UsernamePasswordAuthenticationToken(req.identifier().trim(), req.password()));
        } catch (AuthenticationException e) {
            throttle.recordFailure(req.identifier(), ip);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid credentials");
        }
        AppUser user = (AppUser) auth.getPrincipal();
        if (user.role() != req.portal()) {
            // Same generic message: do not reveal that the account exists under another portal.
            throttle.recordFailure(req.identifier(), ip);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid credentials");
        }
        throttle.recordSuccess(req.identifier());
        user.eraseCredentials();
        request.getSession(true);
        request.changeSessionId();
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, user.getAuthorities()));
        SecurityContextHolder.setContext(context);
        contextRepo.saveContext(context, request, response);
        users.findById(user.id()).ifPresent(u -> { u.lastLoginAt = Instant.now(); users.save(u); });
        return me();
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> register(@Valid @RequestBody RegisterRequest r, HttpServletRequest request) {
        if (!throttle.tryAcquire("register:" + request.getRemoteAddr(), 10)) {
            throw ApiException.tooMany("Too many registrations from this network. Try again later.");
        }
        accounts.registerStudent(new AccountService.StudentSignup(r.fullName(), r.registerNumber(), r.department(),
                r.email(), r.phone(), r.password(), r.confirmPassword()));
        return Map.of("message", "Account created. You can sign in now.");
    }

    @PostMapping("/logout")
    public Map<String, Object> logout(HttpServletRequest request) {
        var session = request.getSession(false);
        if (session != null) session.invalidate();
        SecurityContextHolder.clearContext();
        return Map.of("message", "Signed out");
    }

    @GetMapping("/me")
    public Map<String, Object> me() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a == null || !(a.getPrincipal() instanceof AppUser p)) {
            Map<String, Object> anon = new LinkedHashMap<>();
            anon.put("authenticated", false);
            return anon;
        }
        var u = users.findById(p.id()).orElseThrow(() -> ApiException.notFound("User"));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("authenticated", true);
        m.put("id", u.id);
        m.put("email", u.email);
        m.put("fullName", u.fullName);
        m.put("phone", u.phone);
        m.put("role", u.role.name());
        m.put("departmentId", u.departmentId);
        m.put("mustChangePassword", u.mustChangePassword);
        if (u.role == Role.STUDENT) {
            students.findById(u.id).ifPresent(s -> {
                m.put("registerNumber", s.registerNumber);
                m.put("academicDepartment", s.academicDepartment);
            });
        }
        return m;
    }
}
