package com.rapidresq.admin.service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rapidresq.admin.dto.AuditLogResponse;
import com.rapidresq.admin.entity.AuditAction;
import com.rapidresq.admin.entity.AuditLog;
import com.rapidresq.admin.entity.User;
import com.rapidresq.admin.repository.AuditLogRepository;
import com.rapidresq.common.security.ClientIp;
import com.rapidresq.common.security.UserPrincipal;
import com.rapidresq.common.web.PageResponse;


@Service
public class AuditService {


    private static final Set<String> FORBIDDEN_KEY_FRAGMENTS = Set.of("password", "token", "secret", "hash");

    private final AuditLogRepository repository;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public AuditService(AuditLogRepository repository, ObjectMapper objectMapper, Clock clock) {
        this.repository = repository;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }


    public static Map<String, Object> details(Object... keyValues) {
        if (keyValues.length % 2 != 0) {
            throw new IllegalArgumentException("details() expects key/value pairs");
        }
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            if (keyValues[i + 1] != null) {
                map.put(String.valueOf(keyValues[i]), keyValues[i + 1]);
            }
        }
        return map;
    }

    @Transactional
    public void record(UserPrincipal actor, AuditAction action, String entityType, Object entityId,
                       Map<String, Object> details) {
        write(actor == null ? null : actor.id(), actor == null ? null : actor.email(), action, entityType, entityId,
                details);
    }

    @Transactional
    public void record(User actor, AuditAction action, String entityType, Object entityId,
                       Map<String, Object> details) {
        write(actor == null ? null : actor.getId(), actor == null ? null : actor.getEmail(), action, entityType,
                entityId, details);
    }

    @Transactional
    public void recordAnonymous(String attemptedEmail, AuditAction action, String entityType,
                                Map<String, Object> details) {
        write(null, attemptedEmail, action, entityType, null, details);
    }

    private void write(Long actorId, String actorEmail, AuditAction action, String entityType, Object entityId,
                       Map<String, Object> details) {
        repository.save(new AuditLog(actorId, actorEmail, action, entityType,
                entityId == null ? null : String.valueOf(entityId), serialize(details), ClientIp.current(),
                clock.instant()));
    }

    String serialize(Map<String, Object> details) {
        if (details == null || details.isEmpty()) {
            return null;
        }
        Map<String, Object> safe = new LinkedHashMap<>();
        details.forEach((key, value) -> {
            String lower = key.toLowerCase(Locale.ROOT);
            if (FORBIDDEN_KEY_FRAGMENTS.stream().noneMatch(lower::contains)) {
                safe.put(key, value);
            }
        });
        try {
            return objectMapper.writeValueAsString(safe);
        } catch (JsonProcessingException ex) {
            return null;
        }
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditLogResponse> search(AuditAction action, String entityType, String entityId, Long actorId,
                                                 Instant from, Instant to, Pageable pageable) {
        Instant safeFrom = from == null ? Instant.EPOCH : from;
        Instant safeTo = to == null ? clock.instant().plusSeconds(60) : to;
        return PageResponse.of(repository.search(action, blankToNull(entityType), blankToNull(entityId), actorId,
                safeFrom, safeTo, pageable), AuditLogResponse::from);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
