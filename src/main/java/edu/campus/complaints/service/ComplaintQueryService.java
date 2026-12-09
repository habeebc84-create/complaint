package edu.campus.complaints.service;

import edu.campus.complaints.domain.Role;
import edu.campus.complaints.security.AppUser;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Role-scoped complaint search. All filters are bound parameters; sort keys come from a
 * fixed allow-list, so user input never reaches the SQL text.
 */
@Service
public class ComplaintQueryService {
    private final NamedParameterJdbcTemplate jdbc;
    private final AppClock clock;

    public ComplaintQueryService(NamedParameterJdbcTemplate jdbc, AppClock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public record Filter(String q, String category, Long departmentId, String priority, String status,
                         Boolean overdue, LocalDate from, LocalDate to, String sort, Integer page, Integer size) {}

    public record Row(String code, String title, String category, String location, String priority, String status,
                      boolean overdue, boolean anonymous, String studentName, String registerNumber,
                      String academicDepartment, Long departmentId, String departmentName, Instant createdAt,
                      Instant dueAt, Instant resolvedAt, Integer rating, boolean demo) {}

    public record Page(List<Row> items, long total, int page, int size) {}

    private static final Map<String, String> SORTS = Map.of(
            "newest", "c.created_at DESC, c.id DESC",
            "oldest", "c.created_at ASC, c.id ASC",
            "priority", "FIELD(c.priority,'CRITICAL','HIGH','MEDIUM','LOW'), c.created_at DESC",
            "status", "FIELD(c.status,'PENDING','IN_PROGRESS','RESOLVED'), c.created_at DESC",
            "due", "c.due_at ASC");
    private static final Set<String> CATEGORIES = Set.of("CLASSROOM", "LABORATORY", "HOSTEL", "LIBRARY", "INTERNET_WIFI",
            "ELECTRICAL", "WATER_SUPPLY", "SANITATION", "TRANSPORTATION", "INFRASTRUCTURE", "OTHER");

    /** Builds the WHERE clause shared by search, CSV and PDF exports. */
    public String where(AppUser viewer, Filter f, MapSqlParameterSource p) {
        List<String> w = new ArrayList<>();
        if (viewer.role() == Role.STUDENT) { w.add("c.student_id = :viewerId"); p.addValue("viewerId", viewer.id()); }
        if (viewer.role() == Role.DEPARTMENT) { w.add("c.department_id = :viewerDept"); p.addValue("viewerDept", viewer.departmentId() == null ? -1 : viewer.departmentId()); }
        if (f.q() != null && !f.q().isBlank()) {
            String q = f.q().trim();
            p.addValue("qExact", q);
            p.addValue("qLike", "%" + ComplaintService.escapeLike(q.toLowerCase()) + "%");
            if (viewer.role() == Role.ADMIN) {
                w.add("(c.complaint_code = :qExact OR s.register_number = :qExact OR LOWER(c.title) LIKE :qLike OR LOWER(u.full_name) LIKE :qLike)");
            } else {
                w.add("(c.complaint_code = :qExact OR LOWER(c.title) LIKE :qLike)");
            }
        }
        if (f.category() != null && CATEGORIES.contains(f.category())) { w.add("c.category = :cat"); p.addValue("cat", f.category()); }
        if (f.departmentId() != null && viewer.role() == Role.ADMIN) {
            if (f.departmentId() == 0) w.add("c.department_id IS NULL");
            else { w.add("c.department_id = :dept"); p.addValue("dept", f.departmentId()); }
        }
        if (f.priority() != null && Set.of("LOW", "MEDIUM", "HIGH", "CRITICAL").contains(f.priority())) { w.add("c.priority = :pri"); p.addValue("pri", f.priority()); }
        if (f.status() != null && Set.of("PENDING", "IN_PROGRESS", "RESOLVED").contains(f.status())) { w.add("c.status = :st"); p.addValue("st", f.status()); }
        if (Boolean.TRUE.equals(f.overdue())) { w.add("c.status <> 'RESOLVED' AND c.due_at < :now"); p.addValue("now", Timestamp.from(clock.now())); }
        if (f.from() != null) { w.add("c.created_at >= :from"); p.addValue("from", Timestamp.from(f.from().atStartOfDay(clock.zone()).toInstant())); }
        if (f.to() != null) { w.add("c.created_at < :to"); p.addValue("to", Timestamp.from(f.to().plusDays(1).atStartOfDay(clock.zone()).toInstant())); }
        return w.isEmpty() ? "" : " WHERE " + String.join(" AND ", w);
    }

    static final String FROM = " FROM complaints c JOIN users u ON u.id = c.student_id "
            + "LEFT JOIN students s ON s.user_id = c.student_id LEFT JOIN departments d ON d.id = c.department_id "
            + "LEFT JOIN feedback fb ON fb.complaint_id = c.id ";

    public Page search(AppUser viewer, Filter f) {
        int size = f.size() == null ? 20 : Math.max(1, Math.min(f.size(), 100));
        int page = f.page() == null ? 0 : Math.max(0, f.page());
        return new Page(rows(viewer, f, size, page * size), count(viewer, f), page, size);
    }

    public long count(AppUser viewer, Filter f) {
        var p = new MapSqlParameterSource();
        String where = where(viewer, f, p);
        Long n = jdbc.queryForObject("SELECT COUNT(*)" + FROM + where, p, Long.class);
        return n == null ? 0 : n;
    }

    public List<Row> rows(AppUser viewer, Filter f, int limit, int offset) {
        var p = new MapSqlParameterSource();
        String where = where(viewer, f, p);
        String order = SORTS.getOrDefault(f.sort() == null ? "newest" : f.sort(), SORTS.get("newest"));
        p.addValue("limit", limit).addValue("offset", offset);
        Instant now = clock.now();
        boolean hideAnon = viewer.role() == Role.DEPARTMENT;
        return jdbc.query("SELECT c.complaint_code, c.title, c.category, c.location, c.priority, c.status, c.anonymous, "
                        + "u.full_name, s.register_number, s.academic_department, c.department_id, d.name, c.created_at, c.due_at, "
                        + "c.resolved_at, fb.rating, c.demo" + FROM + where + " ORDER BY " + order + " LIMIT :limit OFFSET :offset", p,
                (rs, i) -> {
                    boolean anon = rs.getBoolean(7);
                    Instant due = rs.getTimestamp(14).toInstant();
                    String status = rs.getString(6);
                    boolean masked = hideAnon && anon;
                    Timestamp resolved = rs.getTimestamp(15);
                    Object ratingObj = rs.getObject(16);
                    Integer rating = ratingObj == null ? null : ((Number) ratingObj).intValue();
                    return new Row(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), status,
                            !"RESOLVED".equals(status) && now.isAfter(due), anon,
                            masked ? "Anonymous student" : rs.getString(8), masked ? null : rs.getString(9),
                            masked ? null : rs.getString(10), rs.getObject(11) == null ? null : rs.getLong(11), rs.getString(12),
                            rs.getTimestamp(13).toInstant(), due, resolved == null ? null : resolved.toInstant(),
                            rating, rs.getBoolean(17));
                });
    }
}
