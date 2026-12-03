package me.nilushan.timetables_be.dto.platform;

import me.nilushan.timetables_be.model.enums.SchoolType;

import java.time.OffsetDateTime;

/**
 * Platform-level school summary strictly limited to metadata and aggregate usage statistics.
 * Never includes personal data (teacher names, emails, phones, staff numbers, or timetable contents).
 */
public record PlatformSchoolResponse(
        Long id,
        String censusNo,
        String name,
        SchoolType type,
        String province,
        String zone,
        String district,
        String timezone,
        Boolean active,
        OffsetDateTime deactivatedAt,
        OffsetDateTime deletedAt,
        OffsetDateTime purgeAfter,
        OffsetDateTime createdAt,
        long teacherCount,
        long classCount,
        OffsetDateTime lastLoginAt,
        OffsetDateTime lastTimetableGeneratedAt,
        SchoolSubscriptionResponse subscription
) {}
