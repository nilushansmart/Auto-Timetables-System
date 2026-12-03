package me.nilushan.timetables_be.dto.substitution;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import me.nilushan.timetables_be.model.enums.SubstitutionOutcome;

public record AssignSubstitutionRequest(
        @NotNull(message = "outcome is required (ASSIGNED, FREE_PERIOD, or MERGE_CLASSES)")
        SubstitutionOutcome outcome,

        Long substituteTeacherId,

        Long mergedIntoEntryId,

        @Size(max = 300, message = "notes cannot exceed 300 characters")
        String notes
) {}
