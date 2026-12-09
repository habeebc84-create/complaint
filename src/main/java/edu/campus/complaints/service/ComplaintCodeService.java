package edu.campus.complaints.service;

import java.time.Year;
import java.time.ZoneId;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Issues CMP-YYYY-00001 style IDs. Uses MySQL's atomic
 * INSERT ... ON DUPLICATE KEY UPDATE with LAST_INSERT_ID(expr), so concurrent submissions
 * never receive the same number (row lock on the year's counter row).
 */
@Service
public class ComplaintCodeService {
    private final JdbcTemplate jdbc;
    private final ZoneId zone;

    public ComplaintCodeService(JdbcTemplate jdbc, AppClock clock) {
        this.jdbc = jdbc;
        this.zone = clock.zone();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public String next() {
        int year = Year.now(zone).getValue();
        jdbc.update("INSERT INTO complaint_sequences (seq_year, counter_value) VALUES (?, LAST_INSERT_ID(1)) "
                + "ON DUPLICATE KEY UPDATE counter_value = LAST_INSERT_ID(counter_value + 1)", year);
        Long n = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        return format(year, n == null ? 1 : n);
    }

    public static String format(int year, long number) {
        if (number < 1) throw new IllegalArgumentException("number must be positive");
        return String.format("CMP-%d-%05d", year, number);
    }
}
