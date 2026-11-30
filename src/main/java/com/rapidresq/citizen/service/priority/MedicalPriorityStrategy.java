package com.rapidresq.citizen.service.priority;

import org.springframework.stereotype.Component;

import com.rapidresq.citizen.dto.PriorityFactor;
import com.rapidresq.citizen.dto.PriorityInput;
import com.rapidresq.citizen.entity.IncidentCategory;
import com.rapidresq.citizen.entity.Urgency;

/** Medical emergencies are highly time-critical: immediate urgency escalates. */
@Component
public class MedicalPriorityStrategy extends AbstractPriorityStrategy {

    @Override
    public IncidentCategory supportedCategory() {
        return IncidentCategory.MEDICAL_EMERGENCY;
    }

    @Override
    protected int categoryBase() {
        return 12;
    }

    @Override
    protected String categoryExplanation() {
        return "Medical emergency";
    }

    @Override
    protected PriorityFactor categoryModifier(PriorityInput input) {
        return input.urgency() == Urgency.IMMEDIATE
                ? new PriorityFactor("Time-critical care", 5, "Immediate medical attention required")
                : null;
    }
}
