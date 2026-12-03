package me.nilushan.timetables_be.dto.substitution;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

public record RecordAbsenceRequest(
        @NotNull(message = "teacherId is required")
        Long teacherId,

        LocalDate absentDate,

        LocalDate startDate,

        LocalDate endDate,

        Boolean fullDay,

        List<Short> periodNos,

        @Size(max = 200, message = "reason cannot exceed 200 characters")
        String reason,

        Boolean includeWeekends
) {}
