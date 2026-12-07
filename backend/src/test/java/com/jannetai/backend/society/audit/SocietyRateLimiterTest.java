package com.jannetai.backend.society.audit;

import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.entity.SocietyRole;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SocietyRateLimiterTest {

    static class MovableClock extends Clock {
        Instant now = Instant.parse("2026-12-06T10:00:00Z");

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @AfterEach
    void clear() {
        SocietyContext.clear();
    }

    static void enterAs(long userId) {
        SocietyContext.set(new CurrentSociety(1L, "soc", "Demo Greens", "jn_soc_demo_greens", userId,
                Set.of(SocietyRole.OWNER)));
    }

    @Test
    void theLimitIsPerPersonAndSlides() {
        MovableClock clock = new MovableClock();
        SocietyRateLimiter limiter = new SocietyRateLimiter(clock);
        enterAs(7L);
        for (int i = 0; i < 5; i++) {
            limiter.check(SocietyRateLimiter.Action.SOS);
        }
        assertThatThrownBy(() -> limiter.check(SocietyRateLimiter.Action.SOS))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(e -> assertThat(((ResponseStatusException) e).getStatusCode())
                        .isEqualTo(HttpStatus.TOO_MANY_REQUESTS));

        enterAs(8L);
        limiter.check(SocietyRateLimiter.Action.SOS);

        enterAs(7L);
        limiter.check(SocietyRateLimiter.Action.COMMENT);
        clock.now = clock.now.plus(Duration.ofMinutes(61));
        limiter.check(SocietyRateLimiter.Action.SOS);
    }
}
