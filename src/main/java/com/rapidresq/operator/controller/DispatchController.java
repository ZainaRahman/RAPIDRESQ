package com.rapidresq.operator.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.rapidresq.common.security.UserPrincipal;
import com.rapidresq.operator.service.DispatchService;
import com.rapidresq.rescueteam.dto.AssignmentRequests.CreateAssignmentRequest;
import com.rapidresq.rescueteam.dto.AssignmentResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/** Operators dispatch rescue teams. Shares the {@code /api/v1/assignments} base path with the team endpoints. */
@RestController
@RequestMapping("/api/v1/assignments")
@Tag(name = "Assignments - dispatch", description = "Dispatching rescue teams to verified incidents")
public class DispatchController {

    private final DispatchService service;

    public DispatchController(DispatchService service) {
        this.service = service;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('OPERATOR', 'ADMIN')")
    @Operation(summary = "Assign (or reassign) an available team to a verified incident")
    public ResponseEntity<AssignmentResponse> assign(@AuthenticationPrincipal UserPrincipal principal,
                                                     @Valid @RequestBody CreateAssignmentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.assign(principal, request));
    }
}
