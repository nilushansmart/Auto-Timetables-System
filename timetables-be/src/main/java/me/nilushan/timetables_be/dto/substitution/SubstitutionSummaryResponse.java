package me.nilushan.timetables_be.dto.substitution;

import me.nilushan.timetables_be.model.enums.SubstitutionOutcome;

import java.time.OffsetDateTime;

public record SubstitutionSummaryResponse(
        Long id,
        Long absenceId,
        Long timetableEntryId,
        SubstitutionOutcome outcome,
        Long substituteTeacherId,
        String substituteTeacherName,
        String substituteShortCode,
        Long mergedIntoEntryId,
        String notes,
        Long assignedBy,
        OffsetDateTime assignedAt
) {}
