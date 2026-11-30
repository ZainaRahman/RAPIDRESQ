package com.rapidresq.citizen.service.priority;

import org.springframework.stereotype.Service;

import com.rapidresq.citizen.dto.PriorityAssessment;
import com.rapidresq.citizen.dto.PriorityInput;


@Service
public class PriorityEngine {

    private final PriorityStrategyFactory factory;

    public PriorityEngine(PriorityStrategyFactory factory) {
        this.factory = factory;
    }

    public PriorityAssessment assess(PriorityInput input) {
        return factory.forCategory(input.category()).assess(input);
    }
}
