package me.nilushan.timetables_be.dto.timetable;

import me.nilushan.timetables_be.dto.timeslot.TimeSlotResponse;

import java.time.OffsetDateTime;
import java.util.List;

public record PublicTimetableResponse(
        String schoolName,
        String versionName,
        Integer academicYear,
        Integer termNo,
        OffsetDateTime publishedAt,
        List<TimeSlotResponse> timeSlots,
        List<String> classNames,
        List<String> teacherNames,
        List<TimetableEntryResponse> entries
) {}
