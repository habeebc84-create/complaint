package edu.campus.complaints.web;

import edu.campus.complaints.domain.Department;
import edu.campus.complaints.domain.Priority;
import edu.campus.complaints.domain.Role;
import edu.campus.complaints.domain.Status;
import edu.campus.complaints.repo.DepartmentRepository;
import edu.campus.complaints.repo.UserRepository;
import edu.campus.complaints.security.AppUser;
import edu.campus.complaints.security.CurrentUser;
import edu.campus.complaints.service.*;
import edu.campus.complaints.web.error.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.sql.Timestamp;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin")
public class AdminController {
    private final ComplaintService service;
    private final ComplaintQueryService query;
    private final AnalyticsService analytics;
    private final ReportService reports;
    private final AccountService accounts;
    private final DepartmentRepository departments;
    private final UserRepository users;
    private final NamedParameterJdbcTemplate jdbc;

    public AdminController(ComplaintService service, ComplaintQueryService query, AnalyticsService analytics, ReportService reports,
                           AccountService accounts, DepartmentRepository departments, UserRepository users, NamedParameterJdbcTemplate jdbc) {
        this.service = service;
        this.query = query;
        this.analytics = analytics;
        this.reports = reports;
        this.accounts = accounts;
        this.departments = departments;
        this.users = users;
        this.jdbc = jdbc;
    }

    // ---------------------------------------------------------------- complaints
    public record AssignForm(@NotNull Long departmentId, @Size(max = 500) String note) {}
    public record PriorityForm(@NotNull Priority priority) {}
    public record StatusForm(@NotNull Status status, @Size(max = 2000) String note) {}
    public record NoteForm(@NotBlank @Size(max = 2000) String note) {}

    @GetMapping("/complaints")
    public ComplaintQueryService.Page complaints(ComplaintQueryService.Filter f) { return query.search(CurrentUser.get(), f); }

    @PostMapping("/complaints/{code}/review")
    public Map<String, Object> review(@PathVariable String code) {
        service.markReviewed(CurrentUser.get(), code);
        return Map.of("message", "Marked as reviewed");
    }

    @PostMapping("/complaints/{code}/assign")
    public Map<String, Object> assign(@PathVariable String code, @Valid @RequestBody AssignForm f) {
        service.assign(CurrentUser.get(), code, f.departmentId(), f.note());
        return Map.of("message", "Department assigned");
    }

    @PostMapping("/complaints/{code}/priority")
    public Map<String, Object> priority(@PathVariable String code, @Valid @RequestBody PriorityForm f) {
        service.setPriority(CurrentUser.get(), code, f.priority());
        return Map.of("message", "Priority updated");
    }

    @PostMapping("/complaints/{code}/status")
    public Map<String, Object> status(@PathVariable String code, @Valid @RequestBody StatusForm f) {
        service.updateStatus(CurrentUser.get(), code, f.status(), f.note());
        return Map.of("message", "Status updated");
    }

    @PostMapping("/complaints/{code}/notes")
    public Map<String, Object> note(@PathVariable String code, @Valid @RequestBody NoteForm f) {
        service.addNote(CurrentUser.get(), code, f.note());
        return Map.of("message", "Note added");
    }

    // ---------------------------------------------------------------- dashboard, analytics, reports
    @GetMapping("/dashboard")
    public Map<String, Object> dashboard() {
        AppUser u = CurrentUser.get();
        Map<String, Object> m = new LinkedHashMap<>(analytics.charts(u, new AnalyticsService.Scope(null, null, null)));
        m.put("needsAction", query.rows(u, new ComplaintQueryService.Filter(null, null, 0L, null, "PENDING", null, null, null, "priority", 0, 8), 8, 0));
        m.put("overdueList", query.rows(u, new ComplaintQueryService.Filter(null, null, null, null, null, true, null, null, "due", 0, 8), 8, 0));
        return m;
    }

    @GetMapping("/analytics")
    public Map<String, Object> analytics(AnalyticsService.Scope scope) { return analytics.charts(CurrentUser.get(), scope); }

    @GetMapping("/reports/complaints.csv")
    public ResponseEntity<byte[]> csv(ComplaintQueryService.Filter f) { return ReportSupport.csv(reports, CurrentUser.get(), f); }

    @GetMapping("/reports/complaints.pdf")
    public ResponseEntity<byte[]> pdf(ComplaintQueryService.Filter f) { return ReportSupport.pdf(reports, CurrentUser.get(), f); }

    // ---------------------------------------------------------------- students
    public record StudentForm(
            @NotBlank @Size(min = 2, max = 120) String fullName,
            @NotBlank @Pattern(regexp = "^[A-Za-z0-9/-]{4,30}$", message = "Use 4–30 letters, digits, / or -") String registerNumber,
            @NotBlank @Size(max = 120) String department,
            @NotBlank @Email @Size(max = 190) String email,
            @NotBlank @Size(max = 32) String phone,
            @NotBlank @Size(max = 200) String temporaryPassword) {}

    @PostMapping("/students")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> createStudent(@Valid @RequestBody StudentForm form) {
        var user = accounts.createStudent(new AccountService.StudentDetails(form.fullName(), form.registerNumber(),
                form.department(), form.email(), form.phone()), form.temporaryPassword());
        return Map.of("id", user.id, "message", "Student account created. The student must change the password at first sign-in.");
    }

    @GetMapping("/students")
    public Map<String, Object> students(@RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page) {
        var p = new MapSqlParameterSource();
        String where = " WHERE u.role = 'STUDENT'";
        if (q != null && !q.isBlank()) {
            where += " AND (s.register_number = :q OR LOWER(u.full_name) LIKE :like OR LOWER(u.email) LIKE :like)";
            p.addValue("q", q.trim()).addValue("like", "%" + q.trim().toLowerCase().replace("%", "\\%").replace("_", "\\_") + "%");
        }
        int size = 25;
        p.addValue("limit", size).addValue("offset", Math.max(0, page) * size);
        List<Map<String, Object>> items = jdbc.query("SELECT u.id, u.full_name, u.email, u.phone, u.enabled, u.created_at, u.last_login_at, "
                + "s.register_number, s.academic_department, (SELECT COUNT(*) FROM complaints c WHERE c.student_id = u.id) AS cnt "
                + "FROM users u JOIN students s ON s.user_id = u.id" + where + " ORDER BY u.created_at DESC LIMIT :limit OFFSET :offset", p, (rs, i) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", rs.getLong(1));
            m.put("fullName", rs.getString(2));
            m.put("email", rs.getString(3));
            m.put("phone", rs.getString(4));
            m.put("enabled", rs.getBoolean(5));
            m.put("createdAt", rs.getTimestamp(6).toInstant());
            Timestamp ll = rs.getTimestamp(7);
            m.put("lastLoginAt", ll == null ? null : ll.toInstant());
            m.put("registerNumber", rs.getString(8));
            m.put("academicDepartment", rs.getString(9));
            m.put("complaints", rs.getLong(10));
            return m;
        });
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM users u JOIN students s ON s.user_id = u.id" + where, p, Long.class);
        return Map.of("items", items, "total", total == null ? 0 : total, "page", page, "size", size);
    }

    public record EnabledForm(boolean enabled) {}

    @PostMapping("/students/{id}/enabled")
    @Transactional
    public Map<String, Object> setEnabled(@PathVariable Long id, @RequestBody EnabledForm f) {
        var u = users.findById(id).filter(x -> x.role == Role.STUDENT).orElseThrow(() -> ApiException.notFound("Student"));
        u.enabled = f.enabled();
        users.save(u);
        return Map.of("message", f.enabled() ? "Account enabled" : "Account disabled");
    }

    // ---------------------------------------------------------------- departments
    public record DepartmentForm(@NotBlank @Size(max = 120) String name,
                                 @NotBlank @Pattern(regexp = "^[A-Za-z0-9_-]{2,20}$", message = "2–20 letters, digits, _ or -") String code,
                                 @Size(max = 500) String description, @Email @Size(max = 190) String contactEmail, Boolean active) {}

    public record StaffForm(@NotBlank @Size(min = 2, max = 120) String fullName, @NotBlank @Email @Size(max = 190) String email,
                            @Pattern(regexp = "^$|^\\+?[0-9 ]{10,15}$", message = "Enter a valid phone number") String phone,
                            @NotBlank @Size(max = 200) String temporaryPassword) {}

    @GetMapping("/departments")
    public List<Map<String, Object>> departments() {
        Map<Long, Long> staff = new java.util.HashMap<>();
        jdbc.query("SELECT department_id, COUNT(*) FROM users WHERE role = 'DEPARTMENT' GROUP BY department_id", new MapSqlParameterSource(),
                rs -> { staff.put(rs.getLong(1), rs.getLong(2)); });
        return departments.findAllByOrderByNameAsc().stream().map(d -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", d.id);
            m.put("name", d.name);
            m.put("code", d.code);
            m.put("description", d.description);
            m.put("contactEmail", d.contactEmail);
            m.put("active", d.active);
            m.put("staff", staff.getOrDefault(d.id, 0L));
            return m;
        }).toList();
    }

    @PostMapping("/departments")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> createDepartment(@Valid @RequestBody DepartmentForm f) {
        if (departments.existsByNameIgnoreCase(f.name().trim()) || departments.existsByCodeIgnoreCase(f.code().trim()))
            throw ApiException.conflict("A department with this name or code already exists");
        Department d = new Department();
        apply(d, f);
        departments.save(d);
        return Map.of("id", d.id, "message", "Department created");
    }

    @PutMapping("/departments/{id}")
    @Transactional
    public Map<String, Object> updateDepartment(@PathVariable Long id, @Valid @RequestBody DepartmentForm f) {
        Department d = departments.findById(id).orElseThrow(() -> ApiException.notFound("Department"));
        departments.findAll().stream().filter(o -> !o.id.equals(id)
                && (o.name.equalsIgnoreCase(f.name().trim()) || o.code.equalsIgnoreCase(f.code().trim())))
                .findAny().ifPresent(o -> { throw ApiException.conflict("Another department uses this name or code"); });
        apply(d, f);
        departments.save(d);
        return Map.of("message", "Department updated");
    }

    private static void apply(Department d, DepartmentForm f) {
        d.name = f.name().trim();
        d.code = f.code().trim().toUpperCase();
        d.description = f.description() == null || f.description().isBlank() ? null : f.description().trim();
        d.contactEmail = f.contactEmail() == null || f.contactEmail().isBlank() ? null : f.contactEmail().trim();
        if (f.active() != null) d.active = f.active();
    }

    @GetMapping("/departments/{id}/staff")
    public List<Map<String, Object>> staff(@PathVariable Long id) {
        return users.findByRoleAndDepartmentIdOrderByFullName(Role.DEPARTMENT, id).stream().map(u -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", u.id);
            m.put("fullName", u.fullName);
            m.put("email", u.email);
            m.put("enabled", u.enabled);
            m.put("mustChangePassword", u.mustChangePassword);
            m.put("lastLoginAt", u.lastLoginAt);
            return m;
        }).toList();
    }

    @PostMapping("/departments/{id}/staff")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> createStaff(@PathVariable Long id, @Valid @RequestBody StaffForm f) {
        var u = accounts.createDepartmentStaff(id, f.fullName(), f.email(), f.phone(), f.temporaryPassword());
        return Map.of("id", u.id, "message", "Department login created. They must change the password at first sign-in.");
    }

    @PostMapping("/staff/{userId}/enabled")
    @Transactional
    public Map<String, Object> staffEnabled(@PathVariable Long userId, @RequestBody EnabledForm f) {
        var u = users.findById(userId).filter(x -> x.role == Role.DEPARTMENT).orElseThrow(() -> ApiException.notFound("Staff account"));
        u.enabled = f.enabled();
        users.save(u);
        return Map.of("message", f.enabled() ? "Account enabled" : "Account disabled");
    }

    // ---------------------------------------------------------------- feedback & admins
    @GetMapping("/feedback")
    public List<Map<String, Object>> feedback(@RequestParam(required = false) Integer rating) {
        var p = new MapSqlParameterSource();
        String where = "";
        if (rating != null && rating >= 1 && rating <= 5) { where = " WHERE f.rating = :r"; p.addValue("r", rating); }
        return jdbc.query("SELECT c.complaint_code, c.title, d.name, f.rating, f.comment, f.created_at, u.full_name "
                + "FROM feedback f JOIN complaints c ON c.id = f.complaint_id JOIN users u ON u.id = f.student_id "
                + "LEFT JOIN departments d ON d.id = c.department_id" + where + " ORDER BY f.created_at DESC LIMIT 500", p, (rs, i) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("code", rs.getString(1));
            m.put("title", rs.getString(2));
            m.put("department", rs.getString(3));
            m.put("rating", rs.getInt(4));
            m.put("comment", rs.getString(5));
            m.put("createdAt", rs.getTimestamp(6).toInstant());
            m.put("student", rs.getString(7));
            return m;
        });
    }

    public record AdminForm(@NotBlank @Size(min = 2, max = 120) String fullName, @NotBlank @Email @Size(max = 190) String email,
                            @NotBlank @Size(max = 200) String temporaryPassword) {}

    @PostMapping("/admins")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> createAdmin(@Valid @RequestBody AdminForm f) {
        var u = accounts.createAdmin(f.fullName(), f.email(), f.temporaryPassword(), true);
        return Map.of("id", u.id, "message", "Administrator created. They must change the password at first sign-in.");
    }
}
