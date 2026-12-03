package com.rapidresq.admin.service;

import java.time.Clock;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rapidresq.admin.repository.AuditLogRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class AuditServiceTest {

    private final AuditService service = new AuditService(mock(AuditLogRepository.class), new ObjectMapper(),
            Clock.systemUTC());

    @Test
    void secretsAreNeverSerialised() {
        String json = service.serialize(AuditService.details("reason", "BAD_PASSWORD", "password", "hunter2",
                "accessToken", "eyJ...", "jwtSecret", "s3cr3t", "passwordHash", "$2a$"));
        assertThat(json).isEqualTo("{\"reason\":\"BAD_PASSWORD\"}");
    }

    @Test
    void nullValuesAreSkipped() {
        assertThat(AuditService.details("a", 1, "b", null)).containsOnlyKeys("a");
        assertThat(service.serialize(AuditService.details())).isNull();
    }

    @Test
    void detailsRequireKeyValuePairs() {
        assertThatThrownBy(() -> AuditService.details("lonely")).isInstanceOf(IllegalArgumentException.class);
    }
}
