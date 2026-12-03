package me.nilushan.timetables_be.dto.substitution;

import java.time.LocalDate;
import java.util.List;

public record SubstitutionFairnessReportResponse(
        LocalDate fromDate,
        LocalDate toDate,
        long totalSubstitutions,
        double averagePerTeacher,
        List<TeacherFairnessRow> teachers
) {
    public record TeacherFairnessRow(
            Long teacherId,
            String staffNo,
            String fullName,
            String shortCode,
            int substitutionsCount,
            int weeklyScheduledLoad,
            double deltaFromAverage
    ) {}
}
