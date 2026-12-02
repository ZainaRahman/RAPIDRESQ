package com.rapidresq.operator.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import com.rapidresq.common.security.UserPrincipal;
import com.rapidresq.operator.dto.DashboardDtos.CitizenDashboard;
import com.rapidresq.operator.dto.DashboardDtos.OperatorDashboard;
import com.rapidresq.operator.dto.DashboardDtos.RescueTeamDashboard;

/**
 * Proxy pattern - <b>Proxy</b> (the lab's {@code ProxyImage}).
 * <p>
 * Dashboards poll every 30 s and each one runs about ten aggregate queries. This proxy stands in for
 * {@link DashboardService} and controls access to it:
 * <ul>
 * <li><b>Virtual proxy</b> - like {@code ProxyImage}, the real subject is created only on first use
 * ({@code if (realService == null) ...}); {@code DashboardService} is a lazy bean.</li>
 * <li><b>Caching proxy</b> - like displaying an image that is already loaded, a result computed within the last
 * {@code app.dashboard.cache-ttl} (default 10 s) is returned without querying the database again.</li>
 * </ul>
 * Operator and admin dashboards are shared by all staff; citizen and rescue-team dashboards are cached per user.
 * A TTL of zero disables caching (used in integration tests).
 */
@Primary
@Component
public class CachingDashboardProxy implements DashboardProvider {

    private final ObjectProvider<DashboardService> realServiceProvider;
    private final Duration ttl;
    private final Clock clock;
    private final Map<String, CachedValue> cache = new ConcurrentHashMap<>();

    /** The real subject; null until the first dashboard request. */
    private DashboardService realService;

    public CachingDashboardProxy(ObjectProvider<DashboardService> realServiceProvider,
                                 @Value("${app.dashboard.cache-ttl:PT10S}") Duration ttl, Clock clock) {
        this.realServiceProvider = realServiceProvider;
        this.ttl = ttl;
        this.clock = clock;
    }

    @Override
    public CitizenDashboard citizen(UserPrincipal principal) {
        return cached("citizen:" + principal.id(), () -> realService().citizen(principal));
    }

    @Override
    public OperatorDashboard operator() {
        return cached("operator", () -> realService().operator());
    }

    @Override
    public RescueTeamDashboard rescueTeam(UserPrincipal principal) {
        return cached("team:" + principal.teamId() + ":" + principal.id(), () -> realService().rescueTeam(principal));
    }

    /** Lazily obtains the real subject, exactly like ProxyImage creating RealImage on first display(). */
    private synchronized DashboardService realService() {
        if (realService == null) {
            realService = realServiceProvider.getObject();
        }
        return realService;
    }

    @SuppressWarnings("unchecked")
    private <T> T cached(String key, Supplier<T> loader) {
        if (ttl.isZero() || ttl.isNegative()) {
            return loader.get();
        }
        Instant now = clock.instant();
        CachedValue entry = cache.get(key);
        if (entry != null && entry.expiresAt().isAfter(now)) {
            return (T) entry.value();
        }
        T value = loader.get();
        cache.put(key, new CachedValue(value, now.plus(ttl)));
        return value;
    }

    /** Number of cached dashboards (used by tests). */
    int cachedEntries() {
        return cache.size();
    }

    private record CachedValue(Object value, Instant expiresAt) {
    }
}
