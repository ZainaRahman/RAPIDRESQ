package com.rapidresq.operator.repository;

import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rapidresq.operator.entity.IncidentStatusHistory;

public interface IncidentStatusHistoryRepository extends JpaRepository<IncidentStatusHistory, Long> {

    @EntityGraph(attributePaths = "changedBy")
    List<IncidentStatusHistory> findByIncidentIdOrderByChangedAtAscIdAsc(Long incidentId);

    @EntityGraph(attributePaths = { "changedBy", "incident" })
    @Query("select h from IncidentStatusHistory h order by h.changedAt desc, h.id desc")
    List<IncidentStatusHistory> findRecent(Pageable pageable);

    @EntityGraph(attributePaths = { "changedBy", "incident" })
    @Query("""
            select h from IncidentStatusHistory h
            where h.incident.reporter.id = :reporterId
            order by h.changedAt desc, h.id desc
            """)
    List<IncidentStatusHistory> findRecentForReporter(@Param("reporterId") Long reporterId, Pageable pageable);
}
