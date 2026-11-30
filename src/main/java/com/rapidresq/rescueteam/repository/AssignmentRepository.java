package com.rapidresq.rescueteam.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rapidresq.rescueteam.entity.Assignment;
import com.rapidresq.rescueteam.entity.AssignmentStatus;

public interface AssignmentRepository extends JpaRepository<Assignment, Long> {

    @EntityGraph(attributePaths = { "incident", "team", "assignedBy" })
    @Query("select a from Assignment a where a.id = :id")
    Optional<Assignment> findDetailedById(@Param("id") Long id);

    @EntityGraph(attributePaths = { "team" })
    Optional<Assignment> findFirstByIncidentIdAndStatusIn(Long incidentId, Collection<AssignmentStatus> statuses);

    @EntityGraph(attributePaths = { "team", "assignedBy" })
    List<Assignment> findByIncidentIdOrderByAssignedAtDescIdDesc(Long incidentId);

    boolean existsByIncidentIdAndTeamId(Long incidentId, Long teamId);

    boolean existsByTeamIdAndStatusIn(Long teamId, Collection<AssignmentStatus> statuses);

    @EntityGraph(attributePaths = { "incident", "team", "assignedBy" })
    @Query("""
            select a from Assignment a
            where (:teamId is null or a.team.id = :teamId)
              and a.status in :statuses
            """)
    Page<Assignment> search(@Param("teamId") Long teamId, @Param("statuses") Collection<AssignmentStatus> statuses,
                            Pageable pageable);

    @EntityGraph(attributePaths = { "incident", "team", "assignedBy" })
    @Query("select a from Assignment a where a.team.id = :teamId and a.status in :statuses")
    Optional<Assignment> findActiveByTeamId(@Param("teamId") Long teamId,
                                            @Param("statuses") Collection<AssignmentStatus> statuses);

    @EntityGraph(attributePaths = { "incident", "team" })
    @Query("select a from Assignment a where a.status in :statuses")
    List<Assignment> findAllActive(@Param("statuses") Collection<AssignmentStatus> statuses);

    long countByTeamIdAndStatus(Long teamId, AssignmentStatus status);

    long countByStatusIn(Collection<AssignmentStatus> statuses);
}

