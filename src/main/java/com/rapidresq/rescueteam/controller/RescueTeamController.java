package com.rapidresq.rescueteam.controller;

import java.util.List;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.rapidresq.common.security.UserPrincipal;
import com.rapidresq.common.web.PageRequests;
import com.rapidresq.common.web.PageResponse;
import com.rapidresq.rescueteam.dto.AssignmentResponse;
import com.rapidresq.rescueteam.dto.TeamDtos.AvailabilityRequest;
import com.rapidresq.rescueteam.dto.TeamDtos.RescueTeamRequest;
import com.rapidresq.rescueteam.dto.TeamDtos.RescueTeamResponse;
import com.rapidresq.rescueteam.dto.TeamDtos.TeamMemberResponse;
import com.rapidresq.rescueteam.entity.TeamAvailability;
import com.rapidresq.rescueteam.entity.TeamType;
import com.rapidresq.rescueteam.service.RescueTeamService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/rescue-teams")
@Tag(name = "Rescue teams", description = "Team records, availability and assignment history")
public class RescueTeamController {

    private static final Set<String> ASSIGNMENT_SORTABLE = Set.of("assignedAt", "status", "id");

    private final RescueTeamService service;

    public RescueTeamController(RescueTeamService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('OPERATOR', 'ADMIN')")
    @Operation(summary = "List rescue teams with availability (operator/admin)")
    public List<RescueTeamResponse> list(@RequestParam(required = false) TeamAvailability availability,
                                         @RequestParam(required = false) TeamType type,
                                         @RequestParam(required = false) Boolean active) {
        return service.list(availability, type, active);
    }

    @GetMapping("/mine")
    @PreAuthorize("hasRole('RESCUE_TEAM')")
    @Operation(summary = "The current rescue-team member's own team")
    public RescueTeamResponse mine(@AuthenticationPrincipal UserPrincipal principal) {
        return service.myTeam(principal);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a team (staff, or members of that team)")
    public RescueTeamResponse get(@AuthenticationPrincipal UserPrincipal principal, @PathVariable Long id) {
        return service.get(principal, id);
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Create a rescue team (admin)")
    public ResponseEntity<RescueTeamResponse> create(@AuthenticationPrincipal UserPrincipal principal,
                                                     @Valid @RequestBody RescueTeamRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(principal, request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Update a rescue team (admin)")
    public RescueTeamResponse update(@AuthenticationPrincipal UserPrincipal principal, @PathVariable Long id,
                                     @Valid @RequestBody RescueTeamRequest request) {
        return service.update(principal, id, request);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Deactivate a rescue team (admin); team history is retained")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal UserPrincipal principal, @PathVariable Long id) {
        service.deactivate(principal, id);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/availability")
    @PreAuthorize("hasAnyRole('ADMIN', 'RESCUE_TEAM')")
    @Operation(summary = "Change availability (admin, or a member of the team)")
    public RescueTeamResponse changeAvailability(@AuthenticationPrincipal UserPrincipal principal,
                                                 @PathVariable Long id, @Valid @RequestBody AvailabilityRequest request) {
        return service.changeAvailability(principal, id, request.availability());
    }

    @GetMapping("/{id}/members")
    @Operation(summary = "Active members of a team")
    public List<TeamMemberResponse> members(@AuthenticationPrincipal UserPrincipal principal, @PathVariable Long id) {
        return service.members(principal, id);
    }

    @GetMapping("/{id}/assignments")
    @Operation(summary = "Assignment history of a team")
    public PageResponse<AssignmentResponse> history(@AuthenticationPrincipal UserPrincipal principal,
                                                    @PathVariable Long id,
                                                    @RequestParam(defaultValue = "0") int page,
                                                    @RequestParam(defaultValue = "20") int size,
                                                    @RequestParam(required = false) String sort) {
        return service.assignmentHistory(principal, id,
                PageRequests.of(page, size, sort, ASSIGNMENT_SORTABLE, "assignedAt"));
    }
}
