package com.rapidresq.citizen.service.priority;

import java.util.ArrayList;
import java.util.List;

import com.rapidresq.citizen.dto.PriorityAssessment;
import com.rapidresq.citizen.dto.PriorityFactor;
import com.rapidresq.citizen.dto.PriorityInput;
import com.rapidresq.citizen.entity.PriorityLevel;


public abstract class AbstractPriorityStrategy implements IncidentPriorityStrategy {

    public static final int MAX_SCORE = 100;

    @Override
    public final PriorityAssessment assess(PriorityInput input) {
        List<PriorityFactor> factors = new ArrayList<>();
        factors.add(new PriorityFactor("Category", categoryBase(), categoryExplanation()));
        factors.add(new PriorityFactor("Severity", severityPoints(input), "Severity " + input.severity()));
        factors.add(new PriorityFactor("Urgency", urgencyPoints(input), "Urgency " + input.urgency()));
        factors.add(new PriorityFactor("People affected", peoplePoints(input), peopleExplanation(input)));
        PriorityFactor modifier = categoryModifier(input);
        if (modifier != null && modifier.points() != 0) {
            factors.add(modifier);
        }
        int raw = factors.stream().mapToInt(PriorityFactor::points).sum();
        int score = Math.max(0, Math.min(MAX_SCORE, raw));
        return new PriorityAssessment(score, PriorityLevel.fromScore(score), getClass().getSimpleName(),
                List.copyOf(factors));
    }

    protected abstract int categoryBase();

    protected abstract String categoryExplanation();

    protected PriorityFactor categoryModifier(PriorityInput input) {
        return null;
    }

    static int severityPoints(PriorityInput input) {
        return switch (input.severity()) {
            case LOW -> 5;
            case MODERATE -> 15;
            case HIGH -> 25;
            case CRITICAL -> 35;
        };
    }

    static int urgencyPoints(PriorityInput input) {
        return switch (input.urgency()) {
            case LOW -> 5;
            case MEDIUM -> 12;
            case HIGH -> 20;
            case IMMEDIATE -> 30;
        };
    }


    static int peoplePoints(PriorityInput input) {
        int people = input.peopleOrZero();
        if (people <= 0) {
            return 0;
        }
        if (people == 1) {
            return 4;
        }
        if (people <= 5) {
            return 8;
        }
        if (people <= 20) {
            return 14;
        }
        return 20;
    }

    private static String peopleExplanation(PriorityInput input) {
        return input.peopleAffected() == null ? "Number of people affected unknown"
                : input.peopleAffected() + " people affected";
    }
}