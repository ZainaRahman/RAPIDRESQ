package com.rapidresq.operator.service;

import com.rapidresq.common.security.UserPrincipal;
import com.rapidresq.operator.dto.DashboardDtos.CitizenDashboard;
import com.rapidresq.operator.dto.DashboardDtos.OperatorDashboard;
import com.rapidresq.operator.dto.DashboardDtos.RescueTeamDashboard;

/**
 * Proxy pattern - <b>Subject</b> interface (the lab's {@code Image}). Implemented by the real subject
 * {@link DashboardService} and by {@link CachingDashboardProxy}; the controller only knows this interface.
 */
public interface DashboardProvider {

    CitizenDashboard citizen(UserPrincipal principal);

    OperatorDashboard operator();

    RescueTeamDashboard rescueTeam(UserPrincipal principal);
}
