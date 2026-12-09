package edu.campus.complaints.service;

import edu.campus.complaints.web.error.ApiException;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/** Stores validated uploads in MySQL (Render's free disk is ephemeral) under random names. */
@Service
public class AttachmentService {
    private final JdbcTemplate jdbc;
    private final SecureRandom random = new SecureRandom();

    public record AttachmentInfo(Long id, String kind, String originalName, String contentType, long sizeBytes,
                                 java.sql.Timestamp createdAt) {}
    public record AttachmentData(Long id, Long complaintId, String originalName, String contentType, byte[] data) {}

    public AttachmentService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** Validates every file first, so a bad file rejects the whole batch. */
    public int store(Long complaintId, Long userId, String kind, List<MultipartFile> files) {
        if (files == null) return 0;
        List<MultipartFile> real = files.stream().filter(f -> f != null && !f.isEmpty()).toList();
        if (real.size() > FileValidator.MAX_FILES) throw ApiException.badRequest("Attach at most 5 files at a time");
        record Ok(String name, String type, byte[] data) {}
        List<Ok> ok = real.stream().map(f -> {
            try {
                if (f.getSize() > FileValidator.MAX_BYTES) throw ApiException.badRequest("Each file must be 5 MB or smaller");
                byte[] data = f.getBytes();
                return new Ok(FileValidator.safeName(f.getOriginalFilename()), FileValidator.detect(data, f.getOriginalFilename()), data);
            } catch (IOException e) {
                throw ApiException.badRequest("The upload could not be read");
            }
        }).toList();
        for (Ok f : ok) {
            byte[] r = new byte[16];
            random.nextBytes(r);
            jdbc.update("INSERT INTO complaint_attachments (complaint_id, uploaded_by, kind, original_name, stored_name, content_type, size_bytes, data) "
                    + "VALUES (?,?,?,?,?,?,?,?)", complaintId, userId, kind, f.name(), HexFormat.of().formatHex(r), f.type(), f.data().length, f.data());
        }
        return ok.size();
    }

    public List<AttachmentInfo> list(Long complaintId) {
        return jdbc.query("SELECT id, kind, original_name, content_type, size_bytes, created_at FROM complaint_attachments WHERE complaint_id = ? ORDER BY id",
                (rs, i) -> new AttachmentInfo(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getLong(5), rs.getTimestamp(6)),
                complaintId);
    }

    public AttachmentData load(Long id) {
        List<AttachmentData> r = jdbc.query("SELECT id, complaint_id, original_name, content_type, data FROM complaint_attachments WHERE id = ?",
                (rs, i) -> new AttachmentData(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getBytes(5)), id);
        if (r.isEmpty()) throw ApiException.notFound("Attachment");
        return r.get(0);
    }

}
