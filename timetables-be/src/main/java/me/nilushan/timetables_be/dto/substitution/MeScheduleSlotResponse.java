package me.nilushan.timetables_be.dto.substitution;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public record MeScheduleSlotResponse(
        LocalDate date,
        Short dayOfWeek,
        String dayName,
        Long timeSlotId,
        Short periodNo,
        LocalTime startTime,
        LocalTime endTime,
        String entryType,
        Long timetableEntryId,
        Long substitutionId,
        Long subjectId,
        String subjectCode,
        String subjectNameEn,
        String subjectNameSi,
        String subjectNameTa,
        List<String> classNames,
        Long roomId,
        String roomName,
        String originalTeacherName,
        boolean teacherAbsentOnSlot,
        String notes
) {}
