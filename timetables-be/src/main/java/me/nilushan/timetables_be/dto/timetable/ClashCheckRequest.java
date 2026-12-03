package me.nilushan.timetables_be.dto.timetable;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record ClashCheckRequest(
        @NotNull(message = "lessonId is required")
        Long lessonId,
        Long roomId,
        Long excludeEntryId,
        @NotEmpty(message = "timeSlotIds must not be empty")
        List<Long> timeSlotIds
) {}
