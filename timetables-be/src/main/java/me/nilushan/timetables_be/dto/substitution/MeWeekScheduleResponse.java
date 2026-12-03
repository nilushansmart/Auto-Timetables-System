package me.nilushan.timetables_be.dto.substitution;

import java.time.LocalDate;
import java.util.List;

public record MeWeekScheduleResponse(
        Long teacherId,
        String teacherFullName,
        LocalDate weekStart,
        LocalDate weekEnd,
        int regularPeriodsCount,
        int substitutionDutiesCount,
        List<MeDayScheduleResponse> days
) {}
