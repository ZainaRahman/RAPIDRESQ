package com.rapidresq.citizen.service.priority;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.rapidresq.citizen.dto.PriorityAssessment;
import com.rapidresq.citizen.dto.PriorityFactor;
import com.rapidresq.citizen.dto.PriorityInput;
import com.rapidresq.citizen.entity.IncidentCategory;
import com.rapidresq.citizen.entity.PriorityLevel;
import com.rapidresq.citizen.entity.Severity;
import com.rapidresq.citizen.entity.Urgency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PriorityEngineTest {

    private final PriorityEngine engine = new PriorityEngine(new PriorityStrategyFactory(List.of(
            new FirePriorityStrategy(), new MedicalPriorityStrategy(), new RoadAccidentPriorityStrategy(),
            new NaturalDisasterPriorityStrategy(), new DefaultPriorityStrategy())));

    private PriorityAssessment assess(IncidentCategory c, Severity s, Urgency u, Integer people) {
        return engine.assess(new PriorityInput(c, s, u, people));
    }

    @Nested
    @DisplayName("Priority level thresholds")
    class Thresholds {

        @ParameterizedTest(name = "score {0} -> {1}")
        @CsvSource({ "0,LOW", "34,LOW", "35,MEDIUM", "54,MEDIUM", "55,HIGH", "74,HIGH", "75,CRITICAL", "100,CRITICAL" })
        void boundaries(int score, PriorityLevel expected) {
            assertThat(PriorityLevel.fromScore(score)).isEqualTo(expected);
        }
    }

    @Test
    void worstCaseFireIsCappedAt100AndCritical() {
        // 15 base + 35 severity + 30 urgency + 20 people + 5 occupants = 105 -> capped to 100
        PriorityAssessment result = assess(IncidentCategory.FIRE, Severity.CRITICAL, Urgency.IMMEDIATE, 50);
        assertThat(result.score()).isEqualTo(100);
        assertThat(result.level()).isEqualTo(PriorityLevel.CRITICAL);
        assertThat(result.strategy()).isEqualTo("FirePriorityStrategy");
    }

    @Test
    void minimalOtherIncidentIsLow() {
        // 5 base + 5 severity + 5 urgency + 0 people
        PriorityAssessment result = assess(IncidentCategory.OTHER, Severity.LOW, Urgency.LOW, null);
        assertThat(result.score()).isEqualTo(15);
        assertThat(result.level()).isEqualTo(PriorityLevel.LOW);
        assertThat(result.strategy()).isEqualTo("DefaultPriorityStrategy");
    }

    @Test
    void breakdownExplainsEveryPoint() {
        PriorityAssessment result = assess(IncidentCategory.MEDICAL_EMERGENCY, Severity.HIGH, Urgency.HIGH, 1);
        // 12 + 25 + 20 + 4 = 61
        assertThat(result.score()).isEqualTo(61);
        assertThat(result.level()).isEqualTo(PriorityLevel.HIGH);
        assertThat(result.factors()).extracting(PriorityFactor::points).containsExactly(12, 25, 20, 4);
        assertThat(result.factors().stream().mapToInt(PriorityFactor::points).sum()).isEqualTo(result.score());
    }

    @ParameterizedTest(name = "{0} people -> {1} points")
    @CsvSource({ "0,0", "1,4", "2,8", "5,8", "6,14", "20,14", "21,20", "5000,20" })
    void peopleAffectedBands(int people, int points) {
        assertThat(AbstractPriorityStrategy.peoplePoints(
                new PriorityInput(IncidentCategory.OTHER, Severity.LOW, Urgency.LOW, people))).isEqualTo(points);
    }

    @Test
    void unknownPeopleCountsAsZero() {
        assertThat(AbstractPriorityStrategy.peoplePoints(
                new PriorityInput(IncidentCategory.OTHER, Severity.LOW, Urgency.LOW, null))).isZero();
    }

    @Nested
    @DisplayName("Category-specific escalation rules")
    class Modifiers {

        @Test
        void fireEscalatesOnlyWhenPeopleArePresent() {
            int empty = assess(IncidentCategory.FIRE, Severity.MODERATE, Urgency.MEDIUM, 0).score();
            int occupied = assess(IncidentCategory.FIRE, Severity.MODERATE, Urgency.MEDIUM, 1).score();
            assertThat(occupied - empty).isEqualTo(4 + 5); // people band + occupants modifier
        }

        @Test
        void medicalEscalatesOnImmediateUrgency() {
            PriorityAssessment result = assess(IncidentCategory.MEDICAL_EMERGENCY, Severity.HIGH, Urgency.IMMEDIATE, 1);
            // 12 + 25 + 30 + 4 + 5 = 76
            assertThat(result.score()).isEqualTo(76);
            assertThat(result.level()).isEqualTo(PriorityLevel.CRITICAL);
            assertThat(result.factors()).extracting(PriorityFactor::factor).contains("Time-critical care");
        }

        @Test
        void roadAccidentMultiCasualtyThresholdIsThree() {
            int two = assess(IncidentCategory.ROAD_ACCIDENT, Severity.HIGH, Urgency.HIGH, 2).score();
            int three = assess(IncidentCategory.ROAD_ACCIDENT, Severity.HIGH, Urgency.HIGH, 3).score();
            assertThat(two).isEqualTo(12 + 25 + 20 + 8);
            assertThat(three).isEqualTo(two + 5);
        }

        @Test
        void naturalDisasterMassImpactThresholdIsTwenty() {
            int nineteen = assess(IncidentCategory.NATURAL_DISASTER, Severity.HIGH, Urgency.HIGH, 19).score();
            int twenty = assess(IncidentCategory.NATURAL_DISASTER, Severity.HIGH, Urgency.HIGH, 20).score();
            assertThat(twenty - nineteen).isEqualTo(5);
        }
    }

    @Test
    void sameInputAlwaysProducesSameResult() {
        PriorityInput input = new PriorityInput(IncidentCategory.FIRE, Severity.HIGH, Urgency.HIGH, 3);
        assertThat(engine.assess(input)).isEqualTo(engine.assess(input));
    }

    @Nested
    class Factory {

        @Test
        void fallsBackToDefaultForCategoryWithoutStrategy() {
            PriorityStrategyFactory factory = new PriorityStrategyFactory(List.of(new DefaultPriorityStrategy()));
            assertThat(factory.forCategory(IncidentCategory.FIRE)).isInstanceOf(DefaultPriorityStrategy.class);
        }

        @Test
        void rejectsDuplicateStrategies() {
            assertThatThrownBy(() -> new PriorityStrategyFactory(List.of(new FirePriorityStrategy(),
                    new FirePriorityStrategy(), new DefaultPriorityStrategy())))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("Duplicate");
        }

        @Test
        void requiresDefaultStrategy() {
            assertThatThrownBy(() -> new PriorityStrategyFactory(List.of(new FirePriorityStrategy())))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("default");
        }
    }
}
