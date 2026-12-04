package com.rapidresq.common.metrics;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import org.springframework.stereotype.Component;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;

@Component
public class ActiveUserMetrics implements MeterBinder {

    private static final Duration ACTIVE_WINDOW = Duration.ofSeconds(90);

    private final Clock clock;
    private final ConcurrentMap<String, Instant> lastSeenBySession = new ConcurrentHashMap<>();

    public ActiveUserMetrics(Clock clock) {
        this.clock = clock;
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        Gauge.builder("rapidresq.active.users", this, ActiveUserMetrics::activeUserCount)
                .description("Unique browser sessions active in the last 90 seconds")
                .register(registry);
    }

    public void recordHeartbeat(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            throw new IllegalArgumentException("Session ID must not be blank");
        }

        Instant now = clock.instant();
        removeExpired(now);
        lastSeenBySession.put(fingerprint(sessionId), now);
    }

    public int activeUserCount() {
        removeExpired(clock.instant());
        return lastSeenBySession.size();
    }

    private void removeExpired(Instant now) {
        Instant cutoff = now.minus(ACTIVE_WINDOW);
        lastSeenBySession.entrySet().removeIf(entry -> !entry.getValue().isAfter(cutoff));
    }

    private static String fingerprint(String sessionId) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(sessionId.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }
}
