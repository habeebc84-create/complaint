package edu.campus.complaints.web;

import edu.campus.complaints.domain.Category;
import edu.campus.complaints.security.AppUser;
import edu.campus.complaints.security.CurrentUser;
import edu.campus.complaints.service.AnalyticsService;
import edu.campus.complaints.service.ComplaintQueryService;
import edu.campus.complaints.service.ComplaintService;
import edu.campus.complaints.web.error.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/student")
public class StudentController {
    private final ComplaintService service;
    private final ComplaintQueryService query;
    private final AnalyticsService analytics;

    public StudentController(ComplaintService service, ComplaintQueryService query, AnalyticsService analytics) {
        this.service = service;
        this.query = query;
        this.analytics = analytics;
    }

    public record SubmitForm(
            @NotBlank @Size(min = 5, max = 150) String title,
            @NotNull Category category,
            @NotBlank @Size(min = 20, max = 5000) String description,
            @NotBlank @Size(min = 2, max = 150) String location,
            Long departmentId,
            Boolean anonymous) {}

    public record FeedbackForm(@Min(1) @Max(5) int rating, @Size(max = 1000) String comment) {}

    @PostMapping(value = "/complaints", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> submit(@Valid @ModelAttribute SubmitForm form,
                                      @RequestParam(value = "files", required = false) List<MultipartFile> files) {
        var c = service.submit(CurrentUser.get(), new ComplaintService.SubmitRequest(form.title(), form.category(),
                form.description(), form.location(), form.departmentId(), Boolean.TRUE.equals(form.anonymous())), files);
        return Map.of("code", c.code, "message", "Complaint " + c.code + " submitted");
    }

    @GetMapping("/complaints")
    public ComplaintQueryService.Page list(ComplaintQueryService.Filter filter) {
        return query.search(CurrentUser.get(), filter);
    }

    @GetMapping("/complaints/similar")
    public List<ComplaintService.SimilarComplaint> similar(@RequestParam Category category, @RequestParam String location) {
        if (location.length() > 150) throw ApiException.badRequest("Location too long");
        return service.similarOpen(category, location);
    }

    @PostMapping("/complaints/{code}/feedback")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> feedback(@PathVariable String code, @Valid @RequestBody FeedbackForm f) {
        service.submitFeedback(CurrentUser.get(), code, f.rating(), f.comment());
        return Map.of("message", "Thank you for your feedback");
    }

    @GetMapping("/dashboard")
    public Map<String, Object> dashboard() {
        AppUser u = CurrentUser.get();
        var recent = query.rows(u, new ComplaintQueryService.Filter(null, null, null, null, null, null, null, null, "newest", 0, 5), 5, 0);
        var awaitingFeedback = query.rows(u, new ComplaintQueryService.Filter(null, null, null, null, "RESOLVED", null, null, null, "newest", 0, 50), 50, 0)
                .stream().filter(r -> r.rating() == null).toList();
        return Map.of("stats", analytics.charts(u, new AnalyticsService.Scope(null, null, null)),
                "recent", recent, "awaitingFeedback", awaitingFeedback);
    }
}
