package me.nilushan.timetables_be.dto.substitution;

import java.time.LocalDate;
import java.util.List;

public record MeDayScheduleResponse(
        Long teacherId,
        String teacherFullName,
        LocalDate date,
        Short dayOfWeek,
        String dayName,
        boolean absent,
        boolean fullDayAbsent,
        String absenceReason,
        List<MeScheduleSlotResponse> slots
) {}
