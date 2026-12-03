package me.nilushan.timetables_be.dto.zonal;

import java.time.OffsetDateTime;

/**
 * Strictly aggregate school-level summary returned to ZONAL_OFFICER users.
 * Contains NO individual teacher personal data (no names, staff numbers, emails, or phones).
 */
public record ZonalSchoolAggregateResponse(
        Long schoolId,
        String censusNo,
        String schoolName,
        String schoolType,
        String province,
        String zone,
        String district,
        Boolean active,
        long teacherCount,
        long classCount,
        String timetableStatus,
        double averageTeacherLoad,
        int maxTeacherLoad,
        long teachersWithNoLessonsCount,
        long subjectCoverageGapCount,
        long substitutionCount,
        OffsetDateTime lastActivityAt
) {}
