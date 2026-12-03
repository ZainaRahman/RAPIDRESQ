package com.rapidresq.citizen.dto;

import com.rapidresq.citizen.entity.IncidentCategory;
import com.rapidresq.citizen.entity.Severity;
import com.rapidresq.citizen.entity.Urgency;


public record PriorityInput(IncidentCategory category, Severity severity, Urgency urgency, Integer peopleAffected) {

    public int peopleOrZero() {
        return peopleAffected == null ? 0 : peopleAffected;
    }
}
