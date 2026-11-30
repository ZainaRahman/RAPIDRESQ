package com.rapidresq.operator.repository;

import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import com.rapidresq.operator.entity.IncidentNote;

public interface IncidentNoteRepository extends JpaRepository<IncidentNote, Long> {

    @EntityGraph(attributePaths = "author")
    List<IncidentNote> findByIncidentIdOrderByCreatedAtAscIdAsc(Long incidentId);
}
