package me.nilushan.timetables_be.dto.substitution;

import java.time.LocalTime;
import java.util.List;

public record AffectedEntryResponse(
        Long timetableEntryId,
        Long versionId,
        Long lessonId,
        Long timeSlotId,
        Short dayOfWeek,
        Short periodNo,
        LocalTime startTime,
        LocalTime endTime,
        Long subjectId,
        String subjectCode,
        String subjectNameEn,
        String subjectNameSi,
        String subjectNameTa,
        List<String> classNames,
        Long roomId,
        String roomName,
        SubstitutionSummaryResponse substitution
) {}
