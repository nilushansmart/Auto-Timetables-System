package me.nilushan.timetables_be.dto.substitution;

import jakarta.validation.constraints.Size;

import java.util.List;

public record UpdateAbsenceRequest(
        Boolean fullDay,
        List<Short> periodNos,
        @Size(max = 200, message = "reason cannot exceed 200 characters")
        String reason
) {}
