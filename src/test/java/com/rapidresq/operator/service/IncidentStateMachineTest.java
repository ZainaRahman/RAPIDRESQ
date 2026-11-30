package com.rapidresq.operator.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import com.rapidresq.citizen.entity.IncidentStatus;
import com.rapidresq.common.exception.InvalidStateTransitionException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IncidentStateMachineTest {

    private final IncidentStateMachine machine = IncidentStateMachine.getInstance();

    @ParameterizedTest(name = "{0} -> {1} is allowed")
    @CsvSource({
            "REPORTED,VERIFIED", "REPORTED,REJECTED", "REPORTED,CANCELLED",
            "VERIFIED,ASSIGNED", "VERIFIED,REJECTED", "VERIFIED,CANCELLED",
            "ASSIGNED,IN_PROGRESS", "ASSIGNED,ASSIGNED", "ASSIGNED,CANCELLED",
            "IN_PROGRESS,RESOLVED", "IN_PROGRESS,ASSIGNED", "IN_PROGRESS,CANCELLED" })
    void validTransitions(IncidentStatus from, IncidentStatus to) {
        assertThatCode(() -> machine.validate(from, to)).doesNotThrowAnyException();
    }

    @ParameterizedTest(name = "{0} -> {1} is rejected")
    @CsvSource({
            "REPORTED,ASSIGNED", "REPORTED,IN_PROGRESS", "REPORTED,RESOLVED",
            "VERIFIED,IN_PROGRESS", "VERIFIED,RESOLVED", "VERIFIED,REPORTED",
            "ASSIGNED,RESOLVED", "ASSIGNED,REJECTED", "IN_PROGRESS,VERIFIED", "IN_PROGRESS,REJECTED" })
    void invalidTransitions(IncidentStatus from, IncidentStatus to) {
        assertThatThrownBy(() -> machine.validate(from, to))
                .isInstanceOf(InvalidStateTransitionException.class)
                .hasMessageContaining(from.name()).hasMessageContaining(to.name());
    }

    @ParameterizedTest
    @EnumSource(value = IncidentStatus.class, names = { "RESOLVED", "REJECTED", "CANCELLED" })
    void terminalStatesAllowNothing(IncidentStatus terminal) {
        assertThat(terminal.isTerminal()).isTrue();
        assertThat(machine.allowedTargets(terminal)).isEmpty();
        for (IncidentStatus target : IncidentStatus.values()) {
            assertThat(machine.canTransition(terminal, target)).isFalse();
        }
    }

    @Test
    void singletonReturnsTheSameInstanceEveryTime() {
        IncidentStateMachine x = IncidentStateMachine.getInstance();
        IncidentStateMachine y = IncidentStateMachine.getInstance();
        IncidentStateMachine z = IncidentStateMachine.getInstance();
        // Same check as the lab manual: all references share one hash code / identity.
        assertThat(x).isSameAs(y).isSameAs(z);
        assertThat(x.hashCode()).isEqualTo(y.hashCode()).isEqualTo(z.hashCode());
    }

    @Test
    void singletonConstructorIsPrivate() throws Exception {
        var constructor = IncidentStateMachine.class.getDeclaredConstructor();
        assertThat(java.lang.reflect.Modifier.isPrivate(constructor.getModifiers())).isTrue();
    }

    @Test
    void singletonIsSafeUnderConcurrentFirstAccess() throws Exception {
        var pool = java.util.concurrent.Executors.newFixedThreadPool(8);
        try {
            var futures = new java.util.ArrayList<java.util.concurrent.Future<IncidentStateMachine>>();
            for (int i = 0; i < 64; i++) {
                futures.add(pool.submit(IncidentStateMachine::getInstance));
            }
            for (var f : futures) {
                assertThat(f.get()).isSameAs(machine);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void allowedTargetsCannotBeModified() {
        assertThatThrownBy(() -> machine.allowedTargets(IncidentStatus.REPORTED).add(IncidentStatus.RESOLVED))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
