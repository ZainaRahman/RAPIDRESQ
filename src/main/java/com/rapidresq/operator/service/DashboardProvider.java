package com.rapidresq.operator.service;

import com.rapidresq.common.security.UserPrincipal;
import com.rapidresq.operator.dto.DashboardDtos.CitizenDashboard;
import com.rapidresq.operator.dto.DashboardDtos.OperatorDashboard;
import com.rapidresq.operator.dto.DashboardDtos.RescueTeamDashboard;


public interface DashboardProvider {

    CitizenDashboard citizen(UserPrincipal principal);

    OperatorDashboard operator();

    RescueTeamDashboard rescueTeam(UserPrincipal principal);
}
