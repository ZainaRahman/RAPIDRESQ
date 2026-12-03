package com.rapidresq.citizen.service.priority;

import org.springframework.stereotype.Component;

import com.rapidresq.citizen.entity.IncidentCategory;

/** Fallback for OTHER and any category without a dedicated policy. */
@Component
public class DefaultPriorityStrategy extends AbstractPriorityStrategy {

    @Override
    public IncidentCategory supportedCategory() {
        return null;
    }

    @Override
    protected int categoryBase() {
        return 5;
    }

    @Override
    protected String categoryExplanation() {
        return "General emergency";
    }
}
