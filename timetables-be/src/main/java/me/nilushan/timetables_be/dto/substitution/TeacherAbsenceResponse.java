package me.nilushan.timetables_be.dto.substitution;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

public record TeacherAbsenceResponse(
        Long id,
        Long schoolId,
        Long teacherId,
        String teacherFullName,
        String teacherShortCode,
        LocalDate absentDate,
        Boolean fullDay,
        List<Short> periodNos,
        String reason,
        Long createdBy,
        OffsetDateTime createdAt,
        int affectedEntriesCount,
        int coveredEntriesCount,
        List<AffectedEntryResponse> affectedEntries
) {}
