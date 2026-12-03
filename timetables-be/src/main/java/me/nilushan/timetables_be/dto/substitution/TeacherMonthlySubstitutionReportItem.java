package me.nilushan.timetables_be.dto.substitution;

public record TeacherMonthlySubstitutionReportItem(
        Long teacherId,
        String staffNo,
        String fullName,
        String shortCode,
        int substitutionsCount,
        int distinctDaysCovered
) {}
