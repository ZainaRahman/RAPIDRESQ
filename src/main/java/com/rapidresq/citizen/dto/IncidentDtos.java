package com.rapidresq.citizen.dto;

import java.time.Instant;
import java.util.List;

import com.rapidresq.admin.entity.Role;
import com.rapidresq.citizen.entity.Incident;
import com.rapidresq.citizen.entity.IncidentCategory;
import com.rapidresq.citizen.entity.IncidentStatus;
import com.rapidresq.citizen.entity.PriorityLevel;
import com.rapidresq.citizen.entity.Severity;
import com.rapidresq.citizen.entity.Urgency;
import com.rapidresq.operator.entity.IncidentNote;
import com.rapidresq.operator.entity.IncidentStatusHistory;
import com.rapidresq.operator.entity.NoteType;
import com.rapidresq.rescueteam.dto.AssignmentResponse;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class IncidentDtos {

    private IncidentDtos() {
    }

    public record CreateIncidentRequest(
            @NotNull IncidentCategory category,
            @NotBlank @Size(min = 5, max = 120) String title,
            @NotBlank @Size(min = 10, max = 4000) String description,
            @NotBlank @Size(min = 5, max = 255) String address,
            @DecimalMin("-90.0") @DecimalMax("90.0") Double latitude,
            @DecimalMin("-180.0") @DecimalMax("180.0") Double longitude,
            @NotNull Severity severity,
            @NotNull Urgency urgency,
            @Min(0) @Max(100000) Integer peopleAffected) {
    }

    public record StatusChangeRequest(@NotNull IncidentStatus status, @Size(max = 500) String reason) {
    }

    public record NoteRequest(@NotBlank @Size(min = 2, max = 2000) String content) {
    }

    public record IncidentSummaryResponse(Long id, String reference, IncidentCategory category, String title,
                                          String address, Severity severity, Urgency urgency, Integer peopleAffected, PriorityLevel priority,
                                          int priorityScore, IncidentStatus status, String reporterName,
                                          Long assignedTeamId, String assignedTeamName, Instant createdAt, Instant updatedAt) {

        public static IncidentSummaryResponse from(Incident i) {
            return new IncidentSummaryResponse(i.getId(), i.getReference(), i.getCategory(), i.getTitle(),
                    i.getAddress(), i.getSeverity(), i.getUrgency(), i.getPeopleAffected(), i.getPriority(),
                    i.getPriorityScore(), i.getStatus(), i.getReporter().getFullName(),
                    i.getAssignedTeam() == null ? null : i.getAssignedTeam().getId(),
                    i.getAssignedTeam() == null ? null : i.getAssignedTeam().getName(), i.getCreatedAt(),
                    i.getUpdatedAt());
        }
    }

    public record ReporterInfo(Long id, String fullName, String email, String phone) {
    }

    public record StatusHistoryResponse(Long id, IncidentStatus fromStatus, IncidentStatus toStatus,
                                        Long changedById, String changedByName, Role changedByRole, String reason, Instant changedAt) {

        public static StatusHistoryResponse from(IncidentStatusHistory h) {
            return new StatusHistoryResponse(h.getId(), h.getFromStatus(), h.getToStatus(), h.getChangedBy().getId(),
                    h.getChangedBy().getFullName(), h.getChangedBy().getRole(), h.getReason(), h.getChangedAt());
        }
    }

    public record NoteResponse(Long id, NoteType type, String content, Long authorId, String authorName,
                               Role authorRole, Instant createdAt) {

        public static NoteResponse from(IncidentNote n) {
            return new NoteResponse(n.getId(), n.getType(), n.getContent(), n.getAuthor().getId(),
                    n.getAuthor().getFullName(), n.getAuthor().getRole(), n.getCreatedAt());
        }
    }

    public record IncidentDetailResponse(
            Long id, String reference, IncidentCategory category, String title, String description,
            String address, Double latitude, Double longitude, Severity severity, Urgency urgency,
            Integer peopleAffected, PriorityLevel priority, PriorityLevel calculatedPriority, int priorityScore,
            IncidentStatus status, String statusReason,
            String resolutionNotes, ReporterInfo reporter, Long assignedTeamId, String assignedTeamName,
            Instant createdAt, Instant updatedAt, Instant verifiedAt, Instant resolvedAt,
            PriorityAssessment priorityAssessment, List<StatusHistoryResponse> statusHistory,
            List<NoteResponse> notes, List<AssignmentResponse> assignments, AssignmentResponse activeAssignment,
            List<String> allowedActions) {
    }
}
