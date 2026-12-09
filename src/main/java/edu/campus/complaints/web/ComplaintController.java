package edu.campus.complaints.web;

import edu.campus.complaints.domain.Complaint;
import edu.campus.complaints.repo.ComplaintRepository;
import edu.campus.complaints.security.AppUser;
import edu.campus.complaints.security.CurrentUser;
import edu.campus.complaints.service.AttachmentService;
import edu.campus.complaints.service.ComplaintService;
import edu.campus.complaints.web.error.ApiException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** Complaint detail, files and history for any role that may see the complaint. */
@RestController
@RequestMapping("/api")
public class ComplaintController {
    private final ComplaintService service;
    private final AttachmentService attachments;
    private final ComplaintRepository complaints;

    public ComplaintController(ComplaintService service, AttachmentService attachments, ComplaintRepository complaints) {
        this.service = service;
        this.attachments = attachments;
        this.complaints = complaints;
    }

    @GetMapping("/complaints/{code}")
    public Map<String, Object> detail(@PathVariable String code) {
        AppUser u = CurrentUser.get();
        return service.detail(u, service.loadForView(u, code));
    }

    @PostMapping(value = "/complaints/{code}/files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> addFiles(@PathVariable String code, @RequestParam("files") List<MultipartFile> files) {
        int n = service.addFiles(CurrentUser.get(), code, files);
        return Map.of("added", n);
    }

    /** Downloads are checked against the complaint's access rules and never rendered as HTML. */
    @GetMapping("/attachments/{id}")
    public ResponseEntity<byte[]> download(@PathVariable Long id) {
        AppUser u = CurrentUser.get();
        var a = attachments.load(id);
        Complaint c = complaints.findById(a.complaintId()).orElseThrow(() -> ApiException.notFound("Attachment"));
        if (!ComplaintService.canView(u, c)) throw ApiException.notFound("Attachment");
        boolean image = a.contentType().startsWith("image/");
        ContentDisposition cd = (image ? ContentDisposition.inline() : ContentDisposition.attachment())
                .filename(a.originalName(), StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, cd.toString())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; img-src 'self'; style-src 'unsafe-inline'; sandbox")
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .contentType(MediaType.parseMediaType(a.contentType()))
                .body(a.data());
    }
}
