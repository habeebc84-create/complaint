package edu.campus.complaints.service;

import java.time.Instant;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Campus time zone used for complaint-ID years, monthly trends and report dates. */
@Component
public class AppClock {
    private final ZoneId zone;

    public AppClock(@Value("${app.time-zone:Asia/Kolkata}") String zone) { this.zone = ZoneId.of(zone); }

    public ZoneId zone() { return zone; }
    public Instant now() { return Instant.now(); }
}
