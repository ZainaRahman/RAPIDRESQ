package com.rapidresq.admin.repository;

import java.time.Instant;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rapidresq.admin.entity.AuditAction;
import com.rapidresq.admin.entity.AuditLog;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    @Query("""
            select a from AuditLog a
            where (:action is null or a.action = :action)
              and (:entityType is null or a.entityType = :entityType)
              and (:entityId is null or a.entityId = :entityId)
              and (:actorId is null or a.actorId = :actorId)
              and (a.createdAt >= :from)
              and (a.createdAt < :to)
            """)
    Page<AuditLog> search(@Param("action") AuditAction action, @Param("entityType") String entityType,
                          @Param("entityId") String entityId, @Param("actorId") Long actorId, @Param("from") Instant from,
                          @Param("to") Instant to, Pageable pageable);

    List<AuditLog> findByEntityTypeAndEntityIdOrderByCreatedAtAsc(String entityType, String entityId);
}

