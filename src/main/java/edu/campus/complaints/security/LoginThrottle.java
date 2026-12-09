package edu.campus.complaints.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * In-memory brute-force guard: after 5 failures for the same identifier or 20 for the
 * same IP inside 15 minutes, further attempts are refused until the window passes.
 * (Per-instance; use a shared store if the app is scaled to several instances.)
 */
@Component
public class LoginThrottle {
    static final int MAX_PER_IDENTIFIER = 5;
    static final int MAX_PER_IP = 20;
    static final Duration WINDOW = Duration.ofMinutes(15);

    private record Bucket(int count, Instant start) {}
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();
    private final Clock clock;

    public LoginThrottle() { this(Clock.systemUTC()); }
    LoginThrottle(Clock clock) { this.clock = clock; }

    public boolean isBlocked(String identifier, String ip) {
        return count("id:" + norm(identifier)) >= MAX_PER_IDENTIFIER || count("ip:" + ip) >= MAX_PER_IP;
    }

    public void recordFailure(String identifier, String ip) {
        bump("id:" + norm(identifier));
        bump("ip:" + ip);
    }

    public void recordSuccess(String identifier) { buckets.remove("id:" + norm(identifier)); }

    /** Generic limiter for other public endpoints (e.g. tracking, registration). */
    public boolean tryAcquire(String key, int max) {
        if (count(key) >= max) return false;
        bump(key);
        return true;
    }

    private int count(String key) {
        Bucket b = buckets.get(key);
        if (b == null) return 0;
        if (b.start().plus(WINDOW).isBefore(clock.instant())) { buckets.remove(key); return 0; }
        return b.count();
    }

    private void bump(String key) {
        Instant now = clock.instant();
        buckets.compute(key, (k, b) -> (b == null || b.start().plus(WINDOW).isBefore(now))
                ? new Bucket(1, now) : new Bucket(b.count() + 1, b.start()));
    }

    private static String norm(String s) { return s == null ? "" : s.trim().toLowerCase(); }

    public void clear() { buckets.clear(); }
}
