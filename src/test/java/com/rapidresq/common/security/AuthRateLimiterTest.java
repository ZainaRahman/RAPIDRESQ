package com.rapidresq.common.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import com.rapidresq.common.exception.RateLimitExceededException;

import static org.assertj.core.api.Assertions.assertThat;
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
            limiter.assertAllowed("login:alice@example.com");
            limiter.recordAttempt("login:alice@example.com");
        }
        assertThatThrownBy(() -> limiter.assertAllowed("login:alice@example.com"))
                .isInstanceOf(RateLimitExceededException.class);
    }

    @Test
    void keysAreIndependent() {
        for (int i = 0; i < 3; i++) {
            limiter.recordAttempt("login:alice@example.com");
        }
        assertThatCode(() -> limiter.assertAllowed("login:bob@example.com")).doesNotThrowAnyException();
    }

    @Test
    void loginRateLimitKeyUsesNormalizedEmail() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("email", " Alice@Example.com ");

        assertThat(SessionLoginHandler.rateLimitKey(request)).isEqualTo("login:alice@example.com");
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
