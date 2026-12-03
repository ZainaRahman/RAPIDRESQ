package com.rapidresq.citizen.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.rapidresq.citizen.dto.NotificationResponse;
import com.rapidresq.citizen.service.NotificationService;
import com.rapidresq.common.security.UserPrincipal;
import com.rapidresq.common.web.PageResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/v1/notifications")
@Tag(name = "Notifications", description = "Database-backed in-app notifications (clients poll for updates)")
public class NotificationController {

    private final NotificationService service;

    public NotificationController(NotificationService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "List the current user's notifications")
    public PageResponse<NotificationResponse> list(@AuthenticationPrincipal UserPrincipal user,
                                                   @RequestParam(defaultValue = "false") boolean unreadOnly,
                                                   @RequestParam(defaultValue = "0") int page,
                                                   @RequestParam(defaultValue = "20") int size) {
        return service.list(user, unreadOnly, page, size);
    }

    @PatchMapping("/{id}/read")
    @Operation(summary = "Mark one notification as read")
    public NotificationResponse markRead(@AuthenticationPrincipal UserPrincipal user, @PathVariable Long id) {
        return service.markRead(user, id);
    }
}
