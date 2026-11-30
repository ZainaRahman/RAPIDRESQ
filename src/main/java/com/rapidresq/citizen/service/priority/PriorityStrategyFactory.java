package com.rapidresq.citizen.service.priority;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.rapidresq.citizen.entity.IncidentCategory;


@Component
public class PriorityStrategyFactory {

    private final Map<IncidentCategory, IncidentPriorityStrategy> strategies = new EnumMap<>(IncidentCategory.class);
    private final IncidentPriorityStrategy fallback;

    public PriorityStrategyFactory(List<IncidentPriorityStrategy> available) {
        IncidentPriorityStrategy defaultStrategy = null;
        for (IncidentPriorityStrategy strategy : available) {
            IncidentCategory category = strategy.supportedCategory();
            if (category == null) {
                defaultStrategy = strategy;
            } else if (strategies.putIfAbsent(category, strategy) != null) {
                throw new IllegalStateException("Duplicate priority strategy for category " + category);
            }
        }
        if (defaultStrategy == null) {
            throw new IllegalStateException("A default priority strategy is required");
        }
        this.fallback = defaultStrategy;
    }

    public IncidentPriorityStrategy forCategory(IncidentCategory category) {
        return strategies.getOrDefault(category, fallback);
    }
}
