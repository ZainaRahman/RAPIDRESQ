package com.rapidresq.citizen.service.priority;

import org.springframework.stereotype.Component;

import com.rapidresq.citizen.dto.PriorityFactor;
import com.rapidresq.citizen.dto.PriorityInput;
import com.rapidresq.citizen.entity.IncidentCategory;

/** Natural disasters escalate further when they affect a large population. */
@Component
public class NaturalDisasterPriorityStrategy extends AbstractPriorityStrategy {

    @Override
    public IncidentCategory supportedCategory() {
        return IncidentCategory.NATURAL_DISASTER;
    }

    @Override
    protected int categoryBase() {
        return 15;
    }

    @Override
    protected String categoryExplanation() {
        return "Natural disasters can affect wide areas";
    }

    @Override
    protected PriorityFactor categoryModifier(PriorityInput input) {
        return input.peopleOrZero() >= 20
                ? new PriorityFactor("Mass impact", 5, "Twenty or more people affected")
                : null;
    }
}
