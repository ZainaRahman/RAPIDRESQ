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

@Primary
@Component
public class CachingDashboardProxy implements DashboardProvider {

    private final ObjectProvider<DashboardService> realServiceProvider;
    private final Duration ttl;
    private final Clock clock;
    private final Map<String, CachedValue> cache = new ConcurrentHashMap<>();

    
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

    
    int cachedEntries() {
        return cache.size();
    }

    private record CachedValue(Object value, Instant expiresAt) {
    }
}
