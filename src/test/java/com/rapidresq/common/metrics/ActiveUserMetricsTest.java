package com.rapidresq.common.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

class ActiveUserMetricsTest {

    @Test
    void countsUniqueSessionsAndExpiresInactiveSessions() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-04T00:00:00Z"));
        ActiveUserMetrics metrics = new ActiveUserMetrics(clock);

        metrics.recordHeartbeat("session-a");
        metrics.recordHeartbeat("session-a");
        metrics.recordHeartbeat("session-b");
        assertThat(metrics.activeUserCount()).isEqualTo(2);

        clock.advanceSeconds(60);
        metrics.recordHeartbeat("session-a");
        clock.advanceSeconds(31);
        assertThat(metrics.activeUserCount()).isEqualTo(1);

        clock.advanceSeconds(60);
        assertThat(metrics.activeUserCount()).isZero();
    }

    @Test
    void exposesTheActiveCountAsAMicrometerGauge() {
        ActiveUserMetrics metrics = new ActiveUserMetrics(Clock.systemUTC());
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        metrics.bindTo(registry);
        metrics.recordHeartbeat("session-a");

        assertThat(registry.get("rapidresq.active.users").gauge().value()).isEqualTo(1);
    }

    private static final class MutableClock extends Clock {

        private Instant instant;

        private MutableClock(Instant instant) {
            this.instant = instant;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }

        private void advanceSeconds(long seconds) {
            instant = instant.plusSeconds(seconds);
        }
    }
}
