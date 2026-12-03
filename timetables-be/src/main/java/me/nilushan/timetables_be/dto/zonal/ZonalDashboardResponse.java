package me.nilushan.timetables_be.dto.zonal;

import java.time.OffsetDateTime;
import java.util.List;

public record ZonalDashboardResponse(
        long totalSchools,
        long schoolsPublished,
        long schoolsDraftOnly,
        long schoolsNoTimetable,
        long totalTeachers,
        long totalClasses,
        double averageTeacherLoad,
        int maxTeacherLoad,
        long totalTeachersWithNoLessons,
        long totalSubjectCoverageGaps,
        long totalSubstitutions,
        OffsetDateTime latestActivityAt,
        List<ZonalGroupSummary> byZone,
        List<ZonalSchoolAggregateResponse> schools
) {
    public record ZonalGroupSummary(
            String groupKey,
            long schoolCount,
            long publishedCount,
            long totalTeachers,
            long totalClasses,
            double averageTeacherLoad,
            int maxTeacherLoad,
            long teachersWithNoLessonsCount,
            long subjectCoverageGapCount,
            long substitutionCount
    ) {}
}
