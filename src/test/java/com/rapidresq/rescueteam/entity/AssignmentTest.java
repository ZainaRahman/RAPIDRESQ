package com.rapidresq.rescueteam.entity;

import java.time.Instant;

import org.junit.jupiter.api.Test;

import com.rapidresq.common.exception.InvalidStateTransitionException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AssignmentTest {

    private final Instant t0 = Instant.parse("2026-01-01T10:00:00Z");

    private Assignment newAssignment() {
        return new Assignment(null, null, null, "note", t0);
    }

    @Test
    void followsAcknowledgeStartCompleteOrder() {
        Assignment a = newAssignment();
        a.acknowledge(t0.plusSeconds(60));
        a.start(t0.plusSeconds(120));
        a.complete(t0.plusSeconds(600));
        assertThat(a.getStatus()).isEqualTo(AssignmentStatus.COMPLETED);
        assertThat(a.getAcknowledgedAt()).isEqualTo(t0.plusSeconds(60));
        assertThat(a.getStartedAt()).isEqualTo(t0.plusSeconds(120));
        assertThat(a.getCompletedAt()).isEqualTo(t0.plusSeconds(600));
    }

    @Test
    void cannotStartBeforeAcknowledging() {
        Assignment a = newAssignment();
        assertThatThrownBy(() -> a.start(t0)).isInstanceOf(InvalidStateTransitionException.class);
    }

    @Test
    void cannotCompleteBeforeStarting() {
        Assignment a = newAssignment();
        a.acknowledge(t0);
        assertThatThrownBy(() -> a.complete(t0)).isInstanceOf(InvalidStateTransitionException.class);
    }

    @Test
    void cannotAcknowledgeTwice() {
        Assignment a = newAssignment();
        a.acknowledge(t0);
        assertThatThrownBy(() -> a.acknowledge(t0)).isInstanceOf(InvalidStateTransitionException.class);
    }

    @Test
    void releaseRecordsReasonAndEndsAssignment() {
        Assignment a = newAssignment();
        a.release("Reassigned", t0.plusSeconds(30));
        assertThat(a.getStatus()).isEqualTo(AssignmentStatus.RELEASED);
        assertThat(a.getStatus().isActive()).isFalse();
        assertThat(a.getReleaseReason()).isEqualTo("Reassigned");
    }

    @Test
    void completedAssignmentCannotBeReleased() {
        Assignment a = newAssignment();
        a.acknowledge(t0);
        a.start(t0);
        a.complete(t0);
        assertThatThrownBy(() -> a.release("late", t0)).isInstanceOf(InvalidStateTransitionException.class);
    }
}
