package com.rapidresq.citizen.dto;

import java.time.Instant;
import java.util.List;

import com.rapidresq.citizen.entity.IncidentCategory;
import com.rapidresq.citizen.entity.IncidentStatus;
import com.rapidresq.citizen.entity.PriorityLevel;

public record IncidentSearchCriteria(String q, List<IncidentCategory> categories, List<IncidentStatus> statuses,
                                     List<PriorityLevel> priorities, Long teamId, Instant from, Instant to) {
}
