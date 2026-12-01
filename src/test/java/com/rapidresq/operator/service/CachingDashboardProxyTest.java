package com.rapidresq.operator.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

import com.rapidresq.admin.entity.Role;
import com.rapidresq.operator.dto.DashboardDtos.CitizenDashboard;
import com.rapidresq.operator.dto.DashboardDtos.OperatorDashboard;

import static com.rapidresq.TestData.principal;
import static com.rapidresq.TestData.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Proxy pattern: the proxy creates the real subject lazily and serves repeated requests from its cache. */
@ExtendWith(MockitoExtension.class)
class CachingDashboardProxyTest {

    @Mock
    ObjectProvider<DashboardService> provider;
    @Mock
    DashboardService realService;

    private final MutableClock clock = new MutableClock();

    @BeforeEach
    void setUp() {
        org.mockito.Mockito.lenient().when(provider.getObject()).thenReturn(realService);
    }

    private CachingDashboardProxy proxy(Duration ttl) {
        return new CachingDashboardProxy(provider, ttl, clock);
    }

    @Test
    void realSubjectIsCreatedOnlyOnFirstUse() {
        CachingDashboardProxy proxy = proxy(Duration.ofSeconds(10));
        verify(provider, never()).getObject();

        when(realService.operator()).thenReturn(mock(OperatorDashboard.class));
        proxy.operator();

        verify(provider, times(1)).getObject();
    }

    @Test
    void repeatedRequestWithinTtlIsServedFromCache() {
        OperatorDashboard dashboard = mock(OperatorDashboard.class);
        when(realService.operator()).thenReturn(dashboard);
        CachingDashboardProxy proxy = proxy(Duration.ofSeconds(10));

        OperatorDashboard first = proxy.operator();
        clock.advance(Duration.ofSeconds(9));
        OperatorDashboard second = proxy.operator();

        assertThat(second).isSameAs(first).isSameAs(dashboard);
        verify(realService, times(1)).operator();
    }

    @Test
    void expiredEntryIsReloadedFromRealSubject() {
        when(realService.operator()).thenReturn(mock(OperatorDashboard.class), mock(OperatorDashboard.class));
        CachingDashboardProxy proxy = proxy(Duration.ofSeconds(10));

        OperatorDashboard first = proxy.operator();
        clock.advance(Duration.ofSeconds(10));
        OperatorDashboard second = proxy.operator();

        assertThat(second).isNotSameAs(first);
        verify(realService, times(2)).operator();
    }

    @Test
    void citizenDashboardsAreCachedPerUser() {
        when(realService.citizen(any())).thenAnswer(inv -> mock(CitizenDashboard.class));
        CachingDashboardProxy proxy = proxy(Duration.ofSeconds(10));
        var alice = principal(user(1L, Role.CITIZEN));
        var bob = principal(user(2L, Role.CITIZEN));

        CitizenDashboard aliceView = proxy.citizen(alice);
        CitizenDashboard bobView = proxy.citizen(bob);

        assertThat(aliceView).isNotSameAs(bobView);
        assertThat(proxy.citizen(alice)).isSameAs(aliceView);
        assertThat(proxy.cachedEntries()).isEqualTo(2);
    }

    @Test
    void zeroTtlDisablesCaching() {
        when(realService.operator()).thenReturn(mock(OperatorDashboard.class));
        CachingDashboardProxy proxy = proxy(Duration.ZERO);

        proxy.operator();
        proxy.operator();

        verify(realService, times(2)).operator();
        assertThat(proxy.cachedEntries()).isZero();
    }

    private static final class MutableClock extends Clock {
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
}
