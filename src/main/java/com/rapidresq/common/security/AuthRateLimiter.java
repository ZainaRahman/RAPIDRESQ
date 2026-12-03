package com.rapidresq.common.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.rapidresq.common.config.AppProperties;
import com.rapidresq.common.exception.RateLimitExceededException;

@Component
public class AuthRateLimiter {

    private final int maxAttempts;
    private final Duration window;
    private final Clock clock;
    private final Map<String, Deque<Instant>> attempts = new ConcurrentHashMap<>();

    @Autowired
    public AuthRateLimiter(AppProperties properties) {
        this(properties.rateLimit().maxAttempts(), properties.rateLimit().window(), Clock.systemUTC());
    }

    AuthRateLimiter(int maxAttempts, Duration window, Clock clock) {
        this.maxAttempts = maxAttempts;
        this.window = window;
        this.clock = clock;
    }

    /** True while the key still has attempts left in the current window. */
    public boolean isAllowed(String key) {
        Deque<Instant> deque = attempts.get(key);
        if (deque == null) {
            return true;
        }
        synchronized (deque) {
            prune(deque);
            return deque.size() < maxAttempts;
        }
    }

    /** Throws {@link RateLimitExceededException} when the key has exhausted its attempts in the window. */
    public void assertAllowed(String key) {
        if (!isAllowed(key)) {
            throw new RateLimitExceededException();
        }
    }

    public void recordAttempt(String key) {
        Deque<Instant> deque = attempts.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (deque) {
            prune(deque);
            deque.addLast(clock.instant());
        }
    }

    public void reset(String key) {
        attempts.remove(key);
    }

    private void prune(Deque<Instant> deque) {
        Instant cutoff = clock.instant().minus(window);
        while (!deque.isEmpty() && deque.peekFirst().isBefore(cutoff)) {
            deque.pollFirst();
        }
    }
}
