package com.rapidresq.rescueteam.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class AssignmentRequests {

    private AssignmentRequests() {
    }


    public record CreateAssignmentRequest(
            @NotNull Long incidentId,
            @NotNull Long teamId,
            @Size(max = 500) String note,
            @Size(max = 500) String reassignReason) {
    }

    public record ResolveAssignmentRequest(@NotBlank @Size(min = 10, max = 4000) String resolutionNotes) {
    }
}
