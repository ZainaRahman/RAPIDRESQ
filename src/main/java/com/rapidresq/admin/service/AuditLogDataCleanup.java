package com.rapidresq.admin.service;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Removes legacy non-operational audit records and IP data when older databases are upgraded.
 */
@Component
@Order(0)
public class AuditLogDataCleanup implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;

    public AuditLogDataCleanup(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        jdbcTemplate.update("""
                delete from audit_logs
                where entity_type not in ('INCIDENT', 'ASSIGNMENT', 'RESCUE_TEAM')
                """);
        jdbcTemplate.execute("alter table audit_logs drop column if exists ip_address");
    }
}
