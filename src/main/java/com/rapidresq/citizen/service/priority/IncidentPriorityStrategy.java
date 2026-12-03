package com.rapidresq.citizen.service.priority;

import com.rapidresq.citizen.dto.PriorityAssessment;
import com.rapidresq.citizen.dto.PriorityInput;
import com.rapidresq.citizen.entity.IncidentCategory;


public interface IncidentPriorityStrategy {

    IncidentCategory supportedCategory();

    PriorityAssessment assess(PriorityInput input);
}
