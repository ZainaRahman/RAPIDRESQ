package com.rapidresq.rescueteam.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rapidresq.rescueteam.entity.RescueTeam;
import com.rapidresq.rescueteam.entity.TeamAvailability;
import com.rapidresq.rescueteam.entity.TeamType;

import jakarta.persistence.LockModeType;

public interface RescueTeamRepository extends JpaRepository<RescueTeam, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from RescueTeam t where t.id = :id")
    Optional<RescueTeam> findByIdForUpdate(@Param("id") Long id);

    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);

    @Query("""
            select t from RescueTeam t
            where (:availability is null or t.availability = :availability)
              and (:type is null or t.type = :type)
              and (:active is null or t.active = :active)
            order by t.name
            """)
    List<RescueTeam> search(@Param("availability") TeamAvailability availability, @Param("type") TeamType type,
                            @Param("active") Boolean active);

    long countByActiveTrue();

    long countByActiveTrueAndAvailability(TeamAvailability availability);
}
