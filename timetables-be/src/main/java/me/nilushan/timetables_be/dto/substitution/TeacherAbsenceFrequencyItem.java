package me.nilushan.timetables_be.dto.substitution;

public record TeacherAbsenceFrequencyItem(
        Long teacherId,
        String staffNo,
        String fullName,
        String shortCode,
        int totalAbsentDays,
        int fullDayAbsences,
        int partialDayAbsences,
        int coveredLessonsCount,
        int uncoveredLessonsCount
) {}
