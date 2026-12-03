package com.rapidresq.citizen.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rapidresq.citizen.entity.Incident;
import com.rapidresq.citizen.entity.IncidentStatus;
import com.rapidresq.citizen.entity.PriorityLevel;
import com.rapidresq.common.repository.CountProjection;

public interface IncidentRepository extends JpaRepository<Incident, Long>, JpaSpecificationExecutor<Incident> {

    @EntityGraph(attributePaths = { "reporter", "assignedTeam" })
    @Query("select i from Incident i where i.id = :id")
    Optional<Incident> findDetailedById(@Param("id") Long id);

    @Override
    @EntityGraph(attributePaths = { "reporter", "assignedTeam" })
    Page<Incident> findAll(Specification<Incident> spec, Pageable pageable);

    long countByStatusIn(Collection<IncidentStatus> statuses);

    long countByStatus(IncidentStatus status);

    long countByStatusInAndPriorityIn(Collection<IncidentStatus> statuses, Collection<PriorityLevel> priorities);

    long countByReporterId(Long reporterId);

    long countByReporterIdAndStatusIn(Long reporterId, Collection<IncidentStatus> statuses);

    @EntityGraph(attributePaths = { "assignedTeam" })
    List<Incident> findTop5ByReporterIdOrderByCreatedAtDesc(Long reporterId);

    @EntityGraph(attributePaths = { "assignedTeam" })
    @Query("select i from Incident i where i.status in :statuses order by i.priorityScore desc, i.createdAt asc")
    List<Incident> findQueue(@Param("statuses") Collection<IncidentStatus> statuses, Pageable pageable);

    @Query("select i.category as bucket, count(i) as total from Incident i group by i.category")
    List<CountProjection> countByCategory();

    @Query("select i.status as bucket, count(i) as total from Incident i group by i.status")
    List<CountProjection> countGroupedByStatus();

    @Query("select i.status as bucket, count(i) as total from Incident i where i.reporter.id = :reporterId group by i.status")
    List<CountProjection> countGroupedByStatusForReporter(@Param("reporterId") Long reporterId);

    @Query("select i.priority as bucket, count(i) as total from Incident i where i.status in :statuses group by i.priority")
    List<CountProjection> countByPriorityForStatuses(@Param("statuses") Collection<IncidentStatus> statuses);

    @Query(value = """
            select to_char(date_trunc('day', created_at at time zone 'UTC'), 'YYYY-MM-DD') as bucket, count(*) as total
            from incidents
            where created_at >= :since
            group by 1
            order by 1
            """, nativeQuery = true)
    List<CountProjection> countPerDaySince(@Param("since") Instant since);

}
