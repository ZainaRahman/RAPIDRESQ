package com.rapidresq.citizen.dto;

import java.util.List;

import com.rapidresq.citizen.entity.PriorityLevel;

public record PriorityAssessment(int score, PriorityLevel level, String strategy, List<PriorityFactor> factors) {
}

