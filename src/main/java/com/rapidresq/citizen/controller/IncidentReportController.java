package com.rapidresq.citizen.controller;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.rapidresq.citizen.dto.IncidentDtos.CreateIncidentRequest;
import com.rapidresq.citizen.dto.IncidentDtos.IncidentDetailResponse;
import com.rapidresq.citizen.dto.IncidentDtos.IncidentSummaryResponse;
import com.rapidresq.citizen.dto.IncidentSearchCriteria;
import com.rapidresq.citizen.entity.IncidentCategory;
import com.rapidresq.citizen.entity.IncidentStatus;
import com.rapidresq.citizen.entity.PriorityLevel;
import com.rapidresq.citizen.service.IncidentReportService;
import com.rapidresq.common.security.UserPrincipal;
import com.rapidresq.common.web.PageRequests;
import com.rapidresq.common.web.PageResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/**
 * Reporting an emergency and reading incidents. The same endpoints serve every role; what each caller sees is
 * scoped by the service (citizens: own reports, rescue teams: their team's incidents, staff: everything).
 */
@RestController
@RequestMapping("/api/v1/incidents")
@Tag(name = "Incidents - reporting", description = "Report emergencies and follow their progress")
public class IncidentReportController {

    private static final Set<String> SORTABLE = Set.of("createdAt", "updatedAt", "priorityScore", "status",
            "category", "id");

    private final IncidentReportService service;

    public IncidentReportController(IncidentReportService service) {
        this.service = service;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('CITIZEN', 'OPERATOR', 'ADMIN')")
    @Operation(summary = "Report an emergency", description = "Priority is calculated by the server.")
    public ResponseEntity<IncidentDetailResponse> create(@AuthenticationPrincipal UserPrincipal principal,
                                                         @Valid @RequestBody CreateIncidentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(principal, request));
    }

    @GetMapping
    @Operation(summary = "Search incidents visible to the caller",
            description = "Citizens see their own reports; rescue teams see incidents assigned to their team.")
    public PageResponse<IncidentSummaryResponse> search(@AuthenticationPrincipal UserPrincipal principal,
                                                        @RequestParam(required = false) String q,
                                                        @RequestParam(required = false) List<IncidentCategory> category,
                                                        @RequestParam(required = false) List<IncidentStatus> status,
                                                        @RequestParam(required = false) List<PriorityLevel> priority,
                                                        @RequestParam(required = false) Long teamId,
                                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
                                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
                                                        @RequestParam(defaultValue = "0") int page,
                                                        @RequestParam(defaultValue = "20") int size,
                                                        @RequestParam(required = false) String sort) {
        IncidentSearchCriteria criteria = new IncidentSearchCriteria(q, category, status, priority, teamId, from, to);
        return service.search(principal, criteria, PageRequests.of(page, size, sort, SORTABLE, "createdAt"));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Incident details, timeline and permitted actions")
    public IncidentDetailResponse get(@AuthenticationPrincipal UserPrincipal principal, @PathVariable Long id) {
        return service.get(principal, id);
    }
}