package com.rapidresq.common.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

import org.junit.jupiter.api.Test;

import com.rapidresq.common.exception.RateLimitExceededException;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuthRateLimiterTest {

    /** Minimal mutable clock for deterministic window tests. */
    private static final class TestClock extends Clock {
        private Instant now = Instant.parse("2026-01-01T00:00:00Z");

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("UTC");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private final TestClock clock = new TestClock();
    private final AuthRateLimiter limiter = new AuthRateLimiter(3, Duration.ofMinutes(5), clock);

    @Test
    void blocksAfterMaxAttemptsWithinWindow() {
        for (int i = 0; i < 3; i++) {
            limiter.assertAllowed("login:1.2.3.4");
            limiter.recordAttempt("login:1.2.3.4");
        }
        assertThatThrownBy(() -> limiter.assertAllowed("login:1.2.3.4"))
                .isInstanceOf(RateLimitExceededException.class);
    }

    @Test
    void keysAreIndependent() {
        for (int i = 0; i < 3; i++) {
            limiter.recordAttempt("login:1.2.3.4");
        }
        assertThatCode(() -> limiter.assertAllowed("login:5.6.7.8")).doesNotThrowAnyException();
    }

    @Test
    void attemptsExpireAfterWindow() {
        for (int i = 0; i < 3; i++) {
            limiter.recordAttempt("k");
        }
        clock.advance(Duration.ofMinutes(5).plusSeconds(1));
        assertThatCode(() -> limiter.assertAllowed("k")).doesNotThrowAnyException();
    }

    @Test
    void resetClearsHistory() {
        for (int i = 0; i < 3; i++) {
            limiter.recordAttempt("k");
        }
        limiter.reset("k");
        assertThatCode(() -> limiter.assertAllowed("k")).doesNotThrowAnyException();
    }
}
