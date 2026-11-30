package com.rapidresq.citizen.service.priority;

import org.springframework.stereotype.Component;

import com.rapidresq.citizen.dto.PriorityFactor;
import com.rapidresq.citizen.dto.PriorityInput;
import com.rapidresq.citizen.entity.IncidentCategory;

@Component
public class FirePriorityStrategy extends AbstractPriorityStrategy {

    @Override
    public IncidentCategory supportedCategory() {
        return IncidentCategory.FIRE;
    }

    @Override
    protected int categoryBase() {
        return 15;
    }

    @Override
    protected String categoryExplanation() {
        return "Fire incidents can escalate rapidly";
    }

    @Override
    protected PriorityFactor categoryModifier(PriorityInput input) {
        return input.peopleOrZero() >= 1
                ? new PriorityFactor("Occupants at risk", 5, "People are present at a fire scene")
                : null;
    }
}
