package edu.campus.complaints.web;

import edu.campus.complaints.security.AppUser;
import edu.campus.complaints.service.AnalyticsService;
import edu.campus.complaints.service.ComplaintQueryService;
import edu.campus.complaints.service.ReportService;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

final class ReportSupport {
    private ReportSupport() {}

    static ResponseEntity<byte[]> csv(ReportService reports, AppUser u, ComplaintQueryService.Filter f) {
        byte[] body = reports.csv(u, f).getBytes(StandardCharsets.UTF_8);
        return file(body, "complaints-" + LocalDate.now() + ".csv", MediaType.parseMediaType("text/csv; charset=UTF-8"));
    }

    static ResponseEntity<byte[]> pdf(ReportService reports, AppUser u, ComplaintQueryService.Filter f) {
        var scope = new AnalyticsService.Scope(f.from(), f.to(), f.departmentId());
        return file(reports.pdf(u, f, scope), "complaint-report-" + LocalDate.now() + ".pdf", MediaType.APPLICATION_PDF);
    }

    private static ResponseEntity<byte[]> file(byte[] body, String name, MediaType type) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .contentType(type).body(body);
    }
}
