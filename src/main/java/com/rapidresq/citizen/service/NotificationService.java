package com.rapidresq.citizen.service;

import java.time.Clock;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rapidresq.citizen.dto.NotificationResponse;
import com.rapidresq.citizen.entity.Notification;
import com.rapidresq.citizen.repository.NotificationRepository;
import com.rapidresq.common.exception.ResourceNotFoundException;
import com.rapidresq.common.security.UserPrincipal;
import com.rapidresq.common.web.PageRequests;
import com.rapidresq.common.web.PageResponse;

/**
 * Users can only ever read and update their own notifications: every query is scoped by recipient id.
 */
@Service
public class NotificationService {

    private final NotificationRepository repository;
    private final Clock clock;

    public NotificationService(NotificationRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<NotificationResponse> list(UserPrincipal user, boolean unreadOnly, int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), PageRequests.MAX_PAGE_SIZE),
                Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        var result = unreadOnly ? repository.findByRecipientIdAndReadFalse(user.id(), pageable)
                : repository.findByRecipientId(user.id(), pageable);
        return PageResponse.of(result, NotificationResponse::from);
    }

    @Transactional
    public NotificationResponse markRead(UserPrincipal user, Long notificationId) {
        // Scoped lookup: another user's notification is indistinguishable from a missing one.
        Notification notification = repository.findByIdAndRecipientId(notificationId, user.id())
                .orElseThrow(() -> new ResourceNotFoundException("Notification", notificationId));
        notification.markRead(clock.instant());
        return NotificationResponse.from(notification);
    }
}
