package com.rapidresq.admin.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import com.rapidresq.admin.entity.Role;
import com.rapidresq.admin.entity.User;
import com.rapidresq.common.repository.CountProjection;

public interface UserRepository extends JpaRepository<User, Long> {

    @EntityGraph(attributePaths = "team")
    Optional<User> findByEmail(String email);

    @Transactional
    @Modifying
    @Query("update User u set u.lastLoginAt = :at where u.id = :id")
    void updateLastLogin(@Param("id") Long id, @Param("at") Instant at);

    boolean existsByEmail(String email);

    List<User> findByRoleAndActiveTrue(Role role);

    List<User> findByTeamIdAndActiveTrue(Long teamId);

    long countByRole(Role role);

    @Query("select u.team.id as bucket, count(u) as total from User u where u.team is not null and u.active = true group by u.team.id")
    List<CountProjection> countActiveMembersByTeam();

    @EntityGraph(attributePaths = "team")
    @Query("""
            select u from User u
            where (:role is null or u.role = :role)
              and (:active is null or u.active = :active)
              and (:q is null or lower(u.fullName) like :q or lower(u.email) like :q)
            """)
    Page<User> search(@Param("q") String q, @Param("role") Role role, @Param("active") Boolean active,
                      Pageable pageable);

    @EntityGraph(attributePaths = "team")
    @Query("select u from User u where u.id = :id")
    Optional<User> findWithTeamById(@Param("id") Long id);
}
