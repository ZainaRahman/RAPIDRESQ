package com.rapidresq.citizen.entity;

import java.time.Instant;

import com.rapidresq.admin.entity.User;
import com.rapidresq.citizen.dto.PriorityAssessment;
import com.rapidresq.common.entity.BaseEntity;
import com.rapidresq.rescueteam.entity.RescueTeam;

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
@Table(name = "incidents")
public class Incident extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private IncidentCategory category;

    @Column(nullable = false, length = 120)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(nullable = false, length = 255)
    private String address;

    private Double latitude;

    private Double longitude;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Severity severity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Urgency urgency;

    @Column(name = "people_affected")
    private Integer peopleAffected;

    @Column(name = "priority_score", nullable = false)
    private int priorityScore;

    @Enumerated(EnumType.STRING)
    @Column(name = "calculated_priority", nullable = false, length = 20)
    private PriorityLevel calculatedPriority;


    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PriorityLevel priority;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private IncidentStatus status = IncidentStatus.REPORTED;


    @Column(name = "status_reason", length = 500)
    private String statusReason;

    @Column(name = "resolution_notes", columnDefinition = "TEXT")
    private String resolutionNotes;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reporter_id", nullable = false, updatable = false)
    private User reporter;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_team_id")
    private RescueTeam assignedTeam;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Version
    private long version;

    protected Incident() {
    }

    public Incident(IncidentCategory category, String title, String description, String address, Double latitude,
                    Double longitude, Severity severity, Urgency urgency, Integer peopleAffected, User reporter) {
        this.category = category;
        this.title = title;
        this.description = description;
        this.address = address;
        this.latitude = latitude;
        this.longitude = longitude;
        this.severity = severity;
        this.urgency = urgency;
        this.peopleAffected = peopleAffected;
        this.reporter = reporter;
    }

    public void applyAssessment(PriorityAssessment assessment) {
        this.priorityScore = assessment.score();
        this.calculatedPriority = assessment.level();
        this.priority = assessment.level();
    }

    public String getReference() {
        return reference(id);
    }

    public static String reference(Long id) {
        return id == null ? null : String.format("RR-%06d", id);
    }

    public Long getId() {
        return id;
    }

    public IncidentCategory getCategory() {
        return category;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public String getAddress() {
        return address;
    }

    public Double getLatitude() {
        return latitude;
    }

    public Double getLongitude() {
        return longitude;
    }

    public Severity getSeverity() {
        return severity;
    }

    public Urgency getUrgency() {
        return urgency;
    }

    public Integer getPeopleAffected() {
        return peopleAffected;
    }

    public int getPriorityScore() {
        return priorityScore;
    }

    public PriorityLevel getCalculatedPriority() {
        return calculatedPriority;
    }

    public PriorityLevel getPriority() {
        return priority;
    }

    public IncidentStatus getStatus() {
        return status;
    }


    public void setStatus(IncidentStatus status) {
        this.status = status;
    }

    public String getStatusReason() {
        return statusReason;
    }

    public void setStatusReason(String statusReason) {
        this.statusReason = statusReason;
    }

    public String getResolutionNotes() {
        return resolutionNotes;
    }

    public void setResolutionNotes(String resolutionNotes) {
        this.resolutionNotes = resolutionNotes;
    }

    public User getReporter() {
        return reporter;
    }

    public RescueTeam getAssignedTeam() {
        return assignedTeam;
    }

    public void setAssignedTeam(RescueTeam assignedTeam) {
        this.assignedTeam = assignedTeam;
    }

    public Instant getVerifiedAt() {
        return verifiedAt;
    }

    public void setVerifiedAt(Instant verifiedAt) {
        this.verifiedAt = verifiedAt;
    }

    public Instant getResolvedAt() {
        return resolvedAt;
    }

    public void setResolvedAt(Instant resolvedAt) {
        this.resolvedAt = resolvedAt;
    }

    public long getVersion() {
        return version;
    }
}
