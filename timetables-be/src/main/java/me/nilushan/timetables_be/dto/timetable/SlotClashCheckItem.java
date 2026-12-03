package me.nilushan.timetables_be.dto.timetable;

public record SlotClashCheckItem(
        Long timeSlotId,
        boolean hasClash,
        String clashType,
        String reason
) {}
