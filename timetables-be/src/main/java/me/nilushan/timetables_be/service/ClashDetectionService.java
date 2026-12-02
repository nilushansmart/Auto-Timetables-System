package me.nilushan.timetables_be.service;

import me.nilushan.timetables_be.dto.timetable.ClashCheckResult;
import me.nilushan.timetables_be.dto.timetable.SlotClashCheckItem;

import java.util.List;

public interface ClashDetectionService {
    void validateNoClash(Long schoolId, Long versionId, Long lessonId, Long timeSlotId, Long roomId, Long excludeEntryId);
    ClashCheckResult checkClash(Long schoolId, Long versionId, Long lessonId, Long timeSlotId, Long roomId, Long excludeEntryId);
    List<SlotClashCheckItem> checkClashesBatch(Long schoolId, Long versionId, Long lessonId, List<Long> timeSlotIds, Long roomId, Long excludeEntryId);
}
