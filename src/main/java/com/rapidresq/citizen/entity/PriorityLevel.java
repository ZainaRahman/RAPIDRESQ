package com.rapidresq.citizen.entity;

public enum PriorityLevel {
    LOW,
    MEDIUM,
    HIGH,
    CRITICAL;

    public static final int CRITICAL_THRESHOLD = 75;
    public static final int HIGH_THRESHOLD = 55;
    public static final int MEDIUM_THRESHOLD = 35;

    public static PriorityLevel fromScore(int score) {
        if (score >= CRITICAL_THRESHOLD) {
            return CRITICAL;
        }
        if (score >= HIGH_THRESHOLD) {
            return HIGH;
        }
        if (score >= MEDIUM_THRESHOLD) {
            return MEDIUM;
        }
        return LOW;
    }
}