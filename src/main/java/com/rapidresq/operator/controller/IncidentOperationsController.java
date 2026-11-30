package com.rapidresq.operator.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.rapidresq.citizen.dto.IncidentDtos.IncidentDetailResponse;
import com.rapidresq.citizen.dto.IncidentDtos.NoteRequest;
import com.rapidresq.citizen.dto.IncidentDtos.NoteResponse;
import com.rapidresq.citizen.dto.IncidentDtos.StatusChangeRequest;
import com.rapidresq.common.security.UserPrincipal;
import com.rapidresq.operator.service.IncidentOperationsService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/** Operator actions on an incident. Shares the {@code /api/v1/incidents} base path with the reporting endpoints. */
@RestController
@RequestMapping("/api/v1/incidents")
@Tag(name = "Incidents - operations", description = "Verify, reject, cancel and annotate incidents")
public class IncidentOperationsController {

    private final IncidentOperationsService service;

    public IncidentOperationsController(IncidentOperationsService service) {
        this.service = service;
    }

    @PostMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('OPERATOR', 'ADMIN')")
    @Operation(summary = "Verify, reject or cancel an incident")
    public IncidentDetailResponse changeStatus(@AuthenticationPrincipal UserPrincipal principal,
                                               @PathVariable Long id, @Valid @RequestBody StatusChangeRequest request) {
        return service.changeStatus(principal, id, request);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('CITIZEN', 'OPERATOR', 'ADMIN')")
    @Operation(summary = "Cancel an incident report; owners may cancel only before verification")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal UserPrincipal principal, @PathVariable Long id) {
        service.cancelReport(principal, id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/notes")
    @PreAuthorize("hasAnyRole('OPERATOR', 'ADMIN', 'RESCUE_TEAM')")
    @Operation(summary = "Add an operational note or field progress update")
    public ResponseEntity<NoteResponse> addNote(@AuthenticationPrincipal UserPrincipal principal,
                                                @PathVariable Long id, @Valid @RequestBody NoteRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.addNote(principal, id, request));
    }
}
