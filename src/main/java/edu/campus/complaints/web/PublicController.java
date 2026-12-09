package edu.campus.complaints.web;

import edu.campus.complaints.domain.Category;
import edu.campus.complaints.repo.DepartmentRepository;
import edu.campus.complaints.security.LoginThrottle;
import edu.campus.complaints.service.ComplaintService;
import edu.campus.complaints.web.error.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/public")
public class PublicController {
    private final DepartmentRepository departments;
    private final ComplaintService complaints;
    private final LoginThrottle throttle;
    private final Environment env;
    private final String supportEmail;
    private final String campusName;

    public PublicController(DepartmentRepository departments, ComplaintService complaints, LoginThrottle throttle, Environment env,
                            @Value("${app.support-email:}") String supportEmail, @Value("${app.campus-name:Your Campus}") String campusName) {
        this.departments = departments;
        this.complaints = complaints;
        this.throttle = throttle;
        this.env = env;
        this.supportEmail = supportEmail;
        this.campusName = campusName;
    }

    @GetMapping("/config")
    public Map<String, Object> config() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("campusName", campusName);
        m.put("supportEmail", supportEmail.isBlank() ? null : supportEmail);
        m.put("demoMode", Arrays.asList(env.getActiveProfiles()).contains("demo"));
        m.put("categories", Arrays.stream(Category.values()).map(c -> Map.of("key", c.name(), "label", c.label())).toList());
        m.put("departments", departments.findAllByOrderByNameAsc().stream().filter(d -> d.active)
                .map(d -> Map.of("id", d.id, "name", d.name)).toList());
        m.put("priorities", Map.of("LOW", 168, "MEDIUM", 96, "HIGH", 48, "CRITICAL", 24));
        return m;
    }

    /** Public status lookup by complaint ID; rate-limited and stripped of personal data. */
    @GetMapping("/track/{code}")
    public Map<String, Object> track(@PathVariable String code, HttpServletRequest req) {
        if (!code.matches("(?i)^CMP-\\d{4}-\\d{5,}$")) throw ApiException.badRequest("Complaint IDs look like CMP-2026-00001");
        if (!throttle.tryAcquire("track:" + req.getRemoteAddr(), 30)) throw ApiException.tooMany("Too many lookups. Please wait a few minutes.");
        return complaints.publicTrack(code);
    }
}
