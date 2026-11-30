package com.rapidresq.rescueteam.entity;

import java.time.Instant;

import com.rapidresq.admin.entity.User;
import com.rapidresq.citizen.entity.Incident;
import com.rapidresq.common.exception.InvalidStateTransitionException;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "assignments")
public class Assignment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id", nullable = false, updatable = false)
    private Incident incident;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "team_id", nullable = false, updatable = false)
    private RescueTeam team;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "assigned_by_id", nullable = false, updatable = false)
    private User assignedBy;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AssignmentStatus status = AssignmentStatus.PENDING;

    @Column(name = "dispatch_note", length = 500)
    private String dispatchNote;

    @Column(name = "release_reason", length = 500)
    private String releaseReason;

    @Column(name = "assigned_at", nullable = false)
    private Instant assignedAt;

    @Column(name = "acknowledged_at")
    private Instant acknowledgedAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "released_at")
    private Instant releasedAt;

    @Version
    private long version;

    protected Assignment() {
    }

    public Assignment(Incident incident, RescueTeam team, User assignedBy, String dispatchNote, Instant assignedAt) {
        this.incident = incident;
        this.team = team;
        this.assignedBy = assignedBy;
        this.dispatchNote = dispatchNote;
        this.assignedAt = assignedAt;
    }

    public void acknowledge(Instant at) {
        require(AssignmentStatus.PENDING, AssignmentStatus.ACKNOWLEDGED);
        status = AssignmentStatus.ACKNOWLEDGED;
        acknowledgedAt = at;
    }

    public void start(Instant at) {
        require(AssignmentStatus.ACKNOWLEDGED, AssignmentStatus.IN_PROGRESS);
        status = AssignmentStatus.IN_PROGRESS;
        startedAt = at;
    }

    public void complete(Instant at) {
        require(AssignmentStatus.IN_PROGRESS, AssignmentStatus.COMPLETED);
        status = AssignmentStatus.COMPLETED;
        completedAt = at;
    }

    public void release(String reason, Instant at) {
        if (!status.isActive()) {
            throw new InvalidStateTransitionException(status, AssignmentStatus.RELEASED);
        }
        status = AssignmentStatus.RELEASED;
        releaseReason = reason;
        releasedAt = at;
    }

    private void require(AssignmentStatus expected, AssignmentStatus target) {
        if (status != expected) {
            throw new InvalidStateTransitionException(status, target);
        }
    }

    public Long getId() {
        return id;
    }

    public Incident getIncident() {
        return incident;
    }

    public RescueTeam getTeam() {
        return team;
    }

    public User getAssignedBy() {
        return assignedBy;
    }

    public AssignmentStatus getStatus() {
        return status;
    }

    public String getDispatchNote() {
        return dispatchNote;
    }

    public String getReleaseReason() {
        return releaseReason;
    }

    public Instant getAssignedAt() {
        return assignedAt;
    }

    public Instant getAcknowledgedAt() {
        return acknowledgedAt;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public Instant getReleasedAt() {
        return releasedAt;
    }
}

