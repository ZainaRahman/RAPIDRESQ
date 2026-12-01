package com.rapidresq.operator.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.rapidresq.common.security.UserPrincipal;
import com.rapidresq.operator.dto.DashboardDtos.CitizenDashboard;
import com.rapidresq.operator.dto.DashboardDtos.OperatorDashboard;
import com.rapidresq.operator.dto.DashboardDtos.RescueTeamDashboard;
import com.rapidresq.operator.service.DashboardProvider;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/v1/dashboard")
@Tag(name = "Dashboards", description = "Role-specific statistics computed from live data")
public class DashboardController {

    /** Injected through the interface, so this is the CachingDashboardProxy (Proxy pattern). */
    private final DashboardProvider service;

    public DashboardController(DashboardProvider service) {
        this.service = service;
    }

    @GetMapping("/citizen")
    @PreAuthorize("hasRole('CITIZEN')")
    @Operation(summary = "Citizen dashboard")
    public CitizenDashboard citizen(@AuthenticationPrincipal UserPrincipal principal) {
        return service.citizen(principal);
    }

    @GetMapping("/operator")
    @PreAuthorize("hasAnyRole('OPERATOR', 'ADMIN')")
    @Operation(summary = "Operator command dashboard")
    public OperatorDashboard operator() {
        return service.operator();
    }

    @GetMapping("/rescue-team")
    @PreAuthorize("hasRole('RESCUE_TEAM')")
    @Operation(summary = "Rescue team dashboard")
    public RescueTeamDashboard rescueTeam(@AuthenticationPrincipal UserPrincipal principal) {
        return service.rescueTeam(principal);
    }
}
