package com.rapidresq.citizen.service.priority;

import org.springframework.stereotype.Component;

import com.rapidresq.citizen.dto.PriorityFactor;
import com.rapidresq.citizen.dto.PriorityInput;
import com.rapidresq.citizen.entity.IncidentCategory;

@Component
public class RoadAccidentPriorityStrategy extends AbstractPriorityStrategy {

    @Override
    public IncidentCategory supportedCategory() {
        return IncidentCategory.ROAD_ACCIDENT;
    }

    @Override
    protected int categoryBase() {
        return 12;
    }

    @Override
    protected String categoryExplanation() {
        return "Road traffic accident";
    }

    @Override
    protected PriorityFactor categoryModifier(PriorityInput input) {
        return input.peopleOrZero() >= 3
                ? new PriorityFactor("Multi-casualty collision", 5, "Three or more people involved")
                : null;
    }
}