package edu.campus.complaints.service;

import edu.campus.complaints.web.error.ApiException;
import java.nio.charset.StandardCharsets;

public final class PasswordPolicy {
    private PasswordPolicy() {}

    /** 10–72 bytes (BCrypt limit), at least one letter and one digit. */
    public static void check(String pw) {
        if (pw == null || pw.length() < 10) throw ApiException.badRequest("Password must be at least 10 characters");
        if (pw.getBytes(StandardCharsets.UTF_8).length > 72) throw ApiException.badRequest("Password is too long (max 72 bytes)");
        if (!pw.matches(".*[A-Za-z].*") || !pw.matches(".*\\d.*"))
            throw ApiException.badRequest("Password must contain letters and numbers");
    }
}
