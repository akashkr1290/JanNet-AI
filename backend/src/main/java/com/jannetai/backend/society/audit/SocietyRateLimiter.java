package com.jannetai.backend.society.audit;

import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-person limits on actions that alert or reach many people (SOS, posts,
 * comments, adding daily help, inviting staff). In memory, per backend instance: the pilot
 * runs one backend, and the general 100 requests/minute filter still applies.
 * A person over the limit gets HTTP 429 with how long to wait.
 */
@Component
public class SocietyRateLimiter {

    public enum Action {
        SOS(5, Duration.ofHours(1)),
        POST(10, Duration.ofDays(1)),
        COMMENT(60, Duration.ofDays(1)),
        DAILY_HELP_ADD(20, Duration.ofDays(1)),
        VISITOR_PASS(30, Duration.ofDays(1)),
        STAFF_INVITE(50, Duration.ofDays(1)),
        HOME_INVITE(20, Duration.ofDays(1)),
        BILL_PAYMENT(20, Duration.ofDays(1)),
        EXPECTED_DELIVERY(30, Duration.ofDays(1)),
        MOVE_REQUEST(10, Duration.ofDays(1)),
        AMENITY_BOOKING(20, Duration.ofDays(1)),
        GUARD_REPORT(30, Duration.ofDays(1)),
        GUARD_HANDOVER(10, Duration.ofDays(1));

        final int max;
        final Duration window;

        Action(int max, Duration window) {
            this.max = max;
            this.window = window;
        }
    }

    private final Map<String, Deque<Long>> hits = new ConcurrentHashMap<>();
    private final Clock clock;

    public SocietyRateLimiter() {
        this(Clock.systemUTC());
    }

    SocietyRateLimiter(Clock clock) {
        this.clock = clock;
    }

    /** Counts one use of the action by the current person; HTTP 429 when over the limit. */
    public void check(Action action) {
        CurrentSociety society = SocietyContext.require();
        String key = society.societyId() + ":" + society.userId() + ":" + action.name();
        long now = clock.millis();
        long windowStart = now - action.window.toMillis();
        Deque<Long> times = hits.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (times) {
            while (!times.isEmpty() && times.peekFirst() <= windowStart) {
                times.pollFirst();
            }
            if (times.size() >= action.max) {
                long waitMinutes = Math.max(1, (times.peekFirst() - windowStart + 59_999) / 60_000);
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                        "Too many in a short time. Try again in " + waitMinutes + " minutes.");
            }
            times.addLast(now);
        }
        if (hits.size() > 50_000) {
            hits.entrySet().removeIf(e -> {
                synchronized (e.getValue()) {
                    return e.getValue().isEmpty() || e.getValue().peekLast() <= now - Duration.ofDays(1).toMillis();
                }
            });
        }
    }
}
