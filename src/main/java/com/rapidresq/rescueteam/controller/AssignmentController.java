package com.rapidresq.rescueteam.controller;

import java.util.List;
import java.util.Set;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.rapidresq.common.security.UserPrincipal;
import com.rapidresq.common.web.PageRequests;
import com.rapidresq.common.web.PageResponse;
import com.rapidresq.rescueteam.dto.AssignmentRequests.ResolveAssignmentRequest;
import com.rapidresq.rescueteam.dto.AssignmentResponse;
import com.rapidresq.rescueteam.entity.AssignmentStatus;
import com.rapidresq.rescueteam.service.AssignmentService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;


@RestController
@RequestMapping("/api/v1/assignments")
@Tag(name = "Assignments - rescue team", description = "Rescue teams acknowledge, start and resolve their assignments")
public class AssignmentController {

    private static final Set<String> SORTABLE = Set.of("assignedAt", "status", "id");

    private final AssignmentService service;

    public AssignmentController(AssignmentService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('OPERATOR', 'ADMIN', 'RESCUE_TEAM')")
    @Operation(summary = "List assignments (rescue teams only see their own)")
    public PageResponse<AssignmentResponse> list(@AuthenticationPrincipal UserPrincipal principal,
                                                 @RequestParam(required = false) Long teamId,
                                                 @RequestParam(required = false) List<AssignmentStatus> status,
                                                 @RequestParam(defaultValue = "false") boolean active,
                                                 @RequestParam(defaultValue = "0") int page,
                                                 @RequestParam(defaultValue = "20") int size,
                                                 @RequestParam(required = false) String sort) {
        return service.list(principal, teamId, status, active, PageRequests.of(page, size, sort, SORTABLE, "assignedAt"));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get an assignment")
    public AssignmentResponse get(@AuthenticationPrincipal UserPrincipal principal, @PathVariable Long id) {
        return service.get(principal, id);
    }

    @PostMapping("/{id}/acknowledge")
    @PreAuthorize("hasRole('RESCUE_TEAM')")
    @Operation(summary = "Acknowledge a pending assignment (assigned team only)")
    public AssignmentResponse acknowledge(@AuthenticationPrincipal UserPrincipal principal, @PathVariable Long id) {
        return service.acknowledge(principal, id);
    }

    @PostMapping("/{id}/start")
    @PreAuthorize("hasRole('RESCUE_TEAM')")
    @Operation(summary = "Start the response; incident moves to IN_PROGRESS")
    public AssignmentResponse start(@AuthenticationPrincipal UserPrincipal principal, @PathVariable Long id) {
        return service.start(principal, id);
    }

    @PostMapping("/{id}/resolve")
    @PreAuthorize("hasRole('RESCUE_TEAM')")
    @Operation(summary = "Resolve the incident with resolution notes; team becomes available")
    public AssignmentResponse resolve(@AuthenticationPrincipal UserPrincipal principal, @PathVariable Long id,
                                      @Valid @RequestBody ResolveAssignmentRequest request) {
        return service.resolve(principal, id, request.resolutionNotes());
    }
}
