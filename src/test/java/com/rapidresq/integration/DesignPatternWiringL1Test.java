package com.rapidresq.integration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.rapidresq.operator.service.CachingDashboardProxy;
import com.rapidresq.operator.service.DashboardProvider;
import com.rapidresq.operator.service.IncidentStateMachine;

import static org.assertj.core.api.Assertions.assertThat;

/** Verifies that Spring uses the hand-written Singleton and Proxy objects. */
class DesignPatternWiringL1Test extends Layer1TestSupport {

    @Autowired
    IncidentStateMachine injectedStateMachine;

    @Autowired
    DashboardProvider dashboardProvider;

    @Test
    void springInjectsTheManualSingletonInstance() {
        assertThat(injectedStateMachine).isSameAs(IncidentStateMachine.getInstance());
    }

    @Test
    void controllersReceiveTheDashboardProxy() {
        assertThat(dashboardProvider).isInstanceOf(CachingDashboardProxy.class);
    }
}
