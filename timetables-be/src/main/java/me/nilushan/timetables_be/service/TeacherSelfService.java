package me.nilushan.timetables_be.service;

import me.nilushan.timetables_be.dto.substitution.MeDayScheduleResponse;
import me.nilushan.timetables_be.dto.substitution.MeWeekScheduleResponse;

import java.time.LocalDate;

public interface TeacherSelfService {
    MeDayScheduleResponse getMyToday(LocalDate date, Long requestedTeacherId);
    MeWeekScheduleResponse getMyWeek(LocalDate weekStart, Long requestedTeacherId);
}
