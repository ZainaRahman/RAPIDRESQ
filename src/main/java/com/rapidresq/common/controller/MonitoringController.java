package com.rapidresq.common.controller;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.rapidresq.common.metrics.ActiveUserMetrics;

@RestController
@RequestMapping("/api/v1/monitoring")
public class MonitoringController {

    private final ActiveUserMetrics activeUserMetrics;

    public MonitoringController(ActiveUserMetrics activeUserMetrics) {
        this.activeUserMetrics = activeUserMetrics;
    }

    @PostMapping("/heartbeat")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void heartbeat(HttpServletRequest request) {
        activeUserMetrics.recordHeartbeat(request.getSession().getId());
    }
}
