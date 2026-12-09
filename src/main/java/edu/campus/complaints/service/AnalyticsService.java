package edu.campus.complaints.service;

import edu.campus.complaints.domain.Category;
import edu.campus.complaints.domain.Role;
import edu.campus.complaints.security.AppUser;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

/** Analytics computed live from database records, scoped to the viewer's role. */
@Service
public class AnalyticsService {
    private final NamedParameterJdbcTemplate jdbc;
    private final AppClock clock;

    public AnalyticsService(NamedParameterJdbcTemplate jdbc, AppClock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public record Scope(LocalDate from, LocalDate to, Long departmentId) {}

    private String where(AppUser viewer, Scope s, MapSqlParameterSource p) {
        List<String> w = new ArrayList<>();
        if (viewer.role() == Role.DEPARTMENT) {
            w.add("c.department_id = :dept");
            p.addValue("dept", viewer.departmentId() == null ? -1 : viewer.departmentId());
        } else if (viewer.role() == Role.STUDENT) {
            w.add("c.student_id = :sid");
            p.addValue("sid", viewer.id());
        } else if (s.departmentId() != null) {
            w.add("c.department_id = :dept");
            p.addValue("dept", s.departmentId());
        }
        if (s.from() != null) { w.add("c.created_at >= :from"); p.addValue("from", Timestamp.from(s.from().atStartOfDay(clock.zone()).toInstant())); }
        if (s.to() != null) { w.add("c.created_at < :to"); p.addValue("to", Timestamp.from(s.to().plusDays(1).atStartOfDay(clock.zone()).toInstant())); }
        return w.isEmpty() ? " WHERE 1=1" : " WHERE " + String.join(" AND ", w);
    }

    public Map<String, Object> summary(AppUser viewer, Scope s) {
        var p = new MapSqlParameterSource();
        String where = where(viewer, s, p);
        p.addValue("now", Timestamp.from(clock.now()));
        Map<String, Object> r = new LinkedHashMap<>();
        jdbc.query("SELECT COUNT(*), "
                + "COALESCE(SUM(c.status='PENDING'),0), COALESCE(SUM(c.status='IN_PROGRESS'),0), COALESCE(SUM(c.status='RESOLVED'),0), "
                + "COALESCE(SUM(c.priority IN ('HIGH','CRITICAL') AND c.status<>'RESOLVED'),0), "
                + "COALESCE(SUM(c.status<>'RESOLVED' AND c.due_at < :now),0), "
                + "AVG(CASE WHEN c.resolved_at IS NOT NULL THEN TIMESTAMPDIFF(MINUTE, c.created_at, c.resolved_at) END), "
                + "COALESCE(SUM(c.department_id IS NULL AND c.status<>'RESOLVED'),0) "
                + "FROM complaints c" + where, p, rs -> {
            r.put("total", rs.getLong(1));
            r.put("pending", rs.getLong(2));
            r.put("inProgress", rs.getLong(3));
            r.put("resolved", rs.getLong(4));
            r.put("highPriorityOpen", rs.getLong(5));
            r.put("overdue", rs.getLong(6));
            double avgMin = rs.getDouble(7);
            r.put("avgResolutionHours", rs.wasNull() ? null : Math.round(avgMin / 60.0 * 10) / 10.0);
            r.put("unassigned", rs.getLong(8));
        });
        var fp = new MapSqlParameterSource();
        String fw = where(viewer, s, fp);
        jdbc.query("SELECT COUNT(f.id), AVG(f.rating) FROM feedback f JOIN complaints c ON c.id = f.complaint_id" + fw, fp, rs -> {
            r.put("feedbackCount", rs.getLong(1));
            double avg = rs.getDouble(2);
            r.put("avgRating", rs.wasNull() ? null : Math.round(avg * 10) / 10.0);
        });
        return r;
    }

    public Map<String, Object> charts(AppUser viewer, Scope s) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("summary", summary(viewer, s));
        r.put("byCategory", byCategory(viewer, s));
        r.put("byStatus", group(viewer, s, "c.status"));
        r.put("byPriority", group(viewer, s, "c.priority"));
        r.put("monthly", monthly(viewer, s));
        r.put("departments", departmentPerformance(viewer, s));
        r.put("ratings", ratings(viewer, s));
        return r;
    }

    private List<Map<String, Object>> byCategory(AppUser viewer, Scope s) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (Category c : Category.values()) counts.put(c.name(), 0L);
        group(viewer, s, "c.category").forEach(m -> counts.put((String) m.get("key"), (Long) m.get("count")));
        List<Map<String, Object>> out = new ArrayList<>();
        for (Category c : Category.values()) out.add(Map.of("key", c.name(), "label", c.label(), "count", counts.get(c.name())));
        return out;
    }

    private List<Map<String, Object>> group(AppUser viewer, Scope s, String column) {
        var p = new MapSqlParameterSource();
        String where = where(viewer, s, p);
        // column is one of three fixed literals passed from this class, never user input
        return jdbc.query("SELECT " + column + ", COUNT(*) FROM complaints c" + where + " GROUP BY " + column, p,
                (rs, i) -> Map.<String, Object>of("key", rs.getString(1), "count", rs.getLong(2)));
    }

    /** Submitted vs resolved per month for the last 12 months (or the chosen range). */
    private List<Map<String, Object>> monthly(AppUser viewer, Scope s) {
        LocalDate end = s.to() != null ? s.to() : LocalDate.now(clock.zone());
        LocalDate start = s.from() != null ? s.from() : end.minusMonths(11).withDayOfMonth(1);
        if (start.isBefore(end.minusYears(3))) start = end.minusYears(3);
        Map<YearMonth, long[]> buckets = new LinkedHashMap<>();
        for (YearMonth m = YearMonth.from(start); !m.isAfter(YearMonth.from(end)); m = m.plusMonths(1)) buckets.put(m, new long[2]);
        Scope ranged = new Scope(start, end, s.departmentId());
        var p = new MapSqlParameterSource();
        String where = where(viewer, ranged, p);
        jdbc.query("SELECT c.created_at, c.resolved_at FROM complaints c" + where, p, rs -> {
            YearMonth created = YearMonth.from(rs.getTimestamp(1).toInstant().atZone(clock.zone()));
            long[] b = buckets.get(created);
            if (b != null) b[0]++;
            Timestamp res = rs.getTimestamp(2);
            if (res != null) {
                long[] rb = buckets.get(YearMonth.from(res.toInstant().atZone(clock.zone())));
                if (rb != null) rb[1]++;
            }
        });
        DateTimeFormatter f = DateTimeFormatter.ofPattern("MMM yyyy");
        List<Map<String, Object>> out = new ArrayList<>();
        buckets.forEach((m, v) -> out.add(Map.of("month", m.toString(), "label", m.format(f), "submitted", v[0], "resolved", v[1])));
        return out;
    }

    public List<Map<String, Object>> departmentPerformance(AppUser viewer, Scope s) {
        var p = new MapSqlParameterSource();
        String where = where(viewer, s, p).replaceFirst(" WHERE ", " AND ");
        p.addValue("now", Timestamp.from(clock.now()));
        String deptFilter = "";
        if (viewer.role() == Role.DEPARTMENT) deptFilter = " WHERE d.id = :dept";
        else if (s.departmentId() != null) deptFilter = " WHERE d.id = :dept";
        return jdbc.query("SELECT d.id, d.name, COUNT(c.id), COALESCE(SUM(c.status='RESOLVED'),0), "
                + "COALESCE(SUM(c.status<>'RESOLVED'),0), COALESCE(SUM(c.status<>'RESOLVED' AND c.due_at < :now),0), "
                + "AVG(CASE WHEN c.resolved_at IS NOT NULL THEN TIMESTAMPDIFF(MINUTE, c.created_at, c.resolved_at) END), "
                + "COALESCE(SUM(c.resolved_at IS NOT NULL AND c.resolved_at <= c.due_at),0), AVG(fb.rating) "
                + "FROM departments d LEFT JOIN complaints c ON c.department_id = d.id" + where.replace("1=1", "TRUE")
                + " LEFT JOIN feedback fb ON fb.complaint_id = c.id" + deptFilter
                + " GROUP BY d.id, d.name ORDER BY COUNT(c.id) DESC, d.name", p, (rs, i) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            long assigned = rs.getLong(3), resolved = rs.getLong(4);
            m.put("id", rs.getLong(1));
            m.put("name", rs.getString(2));
            m.put("assigned", assigned);
            m.put("resolved", resolved);
            m.put("open", rs.getLong(5));
            m.put("overdue", rs.getLong(6));
            double avg = rs.getDouble(7);
            m.put("avgResolutionHours", rs.wasNull() ? null : Math.round(avg / 60.0 * 10) / 10.0);
            long onTime = rs.getLong(8);
            m.put("resolutionRate", assigned == 0 ? null : Math.round(resolved * 1000.0 / assigned) / 10.0);
            m.put("onTimeRate", resolved == 0 ? null : Math.round(onTime * 1000.0 / resolved) / 10.0);
            double rating = rs.getDouble(9);
            m.put("avgRating", rs.wasNull() ? null : Math.round(rating * 10) / 10.0);
            return m;
        });
    }

    private List<Map<String, Object>> ratings(AppUser viewer, Scope s) {
        long[] counts = new long[6];
        var p = new MapSqlParameterSource();
        String where = where(viewer, s, p);
        jdbc.query("SELECT f.rating, COUNT(*) FROM feedback f JOIN complaints c ON c.id = f.complaint_id" + where + " GROUP BY f.rating", p,
                rs -> { counts[rs.getInt(1)] = rs.getLong(2); });
        List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 1; i <= 5; i++) out.add(Map.of("rating", i, "count", counts[i]));
        return out;
    }
}
