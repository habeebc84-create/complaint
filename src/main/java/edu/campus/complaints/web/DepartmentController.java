package edu.campus.complaints.web;

import edu.campus.complaints.domain.Status;
import edu.campus.complaints.repo.DepartmentRepository;
import edu.campus.complaints.security.AppUser;
import edu.campus.complaints.security.CurrentUser;
import edu.campus.complaints.service.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Department staff only ever see complaints currently assigned to their department. */
@RestController
@RequestMapping("/api/department")
public class DepartmentController {
    private final ComplaintService service;
    private final ComplaintQueryService query;
    private final AnalyticsService analytics;
    private final ReportService reports;
    private final DepartmentRepository departments;

    public DepartmentController(ComplaintService service, ComplaintQueryService query, AnalyticsService analytics,
                                ReportService reports, DepartmentRepository departments) {
        this.service = service;
        this.query = query;
        this.analytics = analytics;
        this.reports = reports;
        this.departments = departments;
    }

    public record StatusForm(@NotNull Status status, @Size(max = 2000) String note) {}
    public record NoteForm(@NotBlank @Size(max = 2000) String note) {}

    @GetMapping("/dashboard")
    public Map<String, Object> dashboard() {
        AppUser u = CurrentUser.get();
        Map<String, Object> m = new LinkedHashMap<>(analytics.charts(u, new AnalyticsService.Scope(null, null, null)));
        m.put("department", departments.findById(u.departmentId()).map(d -> Map.of("id", d.id, "name", d.name)).orElse(null));
        m.put("queue", query.rows(u, new ComplaintQueryService.Filter(null, null, null, null, "PENDING", null, null, null, "priority", 0, 8), 8, 0));
        m.put("active", query.rows(u, new ComplaintQueryService.Filter(null, null, null, null, "IN_PROGRESS", null, null, null, "due", 0, 8), 8, 0));
        return m;
    }

    @GetMapping("/complaints")
    public ComplaintQueryService.Page complaints(ComplaintQueryService.Filter f) { return query.search(CurrentUser.get(), f); }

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

    @GetMapping("/analytics")
    public Map<String, Object> analytics(AnalyticsService.Scope scope) { return analytics.charts(CurrentUser.get(), scope); }

    @GetMapping("/reports/complaints.csv")
    public ResponseEntity<byte[]> csv(ComplaintQueryService.Filter f) { return ReportSupport.csv(reports, CurrentUser.get(), f); }
}
