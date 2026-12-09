package edu.campus.complaints.service;

import edu.campus.complaints.web.error.ApiException;
import java.util.Locale;

/**
 * Allow-list upload validation by file signature (magic bytes), not by the browser's
 * Content-Type or the file name alone.
 */
public final class FileValidator {
    public static final long MAX_BYTES = 5L * 1024 * 1024;
    public static final int MAX_FILES = 5;

    private FileValidator() {}

    /** Returns the trusted content type for the bytes, or throws 400. */
    public static String detect(byte[] b, String originalName) {
        if (b == null || b.length == 0) throw ApiException.badRequest("Empty file");
        if (b.length > MAX_BYTES) throw ApiException.badRequest("Each file must be 5 MB or smaller");
        String ext = extension(originalName);
        if (starts(b, 0xFF, 0xD8, 0xFF) && (ext.equals("jpg") || ext.equals("jpeg"))) return "image/jpeg";
        if (starts(b, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) && ext.equals("png")) return "image/png";
        if (b.length > 12 && starts(b, 0x52, 0x49, 0x46, 0x46) && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P'
                && ext.equals("webp")) return "image/webp";
        if (starts(b, 0x25, 0x50, 0x44, 0x46, 0x2D) && ext.equals("pdf")) return "application/pdf";
        if (starts(b, 0x50, 0x4B, 0x03, 0x04) && ext.equals("docx"))
            return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        throw ApiException.badRequest("Only JPG, PNG, WEBP, PDF or DOCX files are allowed");
    }

    public static String safeName(String name) {
        String n = name == null ? "file" : name.replaceAll("[\\\\/]", "_");
        n = n.replaceAll("[^A-Za-z0-9._ -]", "_").trim();
        if (n.isEmpty()) n = "file";
        return n.length() > 150 ? n.substring(n.length() - 150) : n;
    }

    static String extension(String name) {
        if (name == null) return "";
        int i = name.lastIndexOf('.');
        return i < 0 ? "" : name.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    private static boolean starts(byte[] b, int... sig) {
        if (b.length < sig.length) return false;
        for (int i = 0; i < sig.length; i++) if ((b[i] & 0xFF) != sig[i]) return false;
        return true;
    }
}
