package me.nilushan.timetables_be.dto.platform;

import me.nilushan.timetables_be.model.enums.UserRole;

import java.time.OffsetDateTime;

/**
 * Operational summary of a school's user accounts for PLATFORM_ADMIN support visibility.
 * Intentionally omits personal identifiers (email, full name, phone, staff number).
 */
public record PlatformSchoolUserSummaryResponse(
        Long userId,
        UserRole role,
        Boolean active,
        boolean pendingPasswordSetup,
        OffsetDateTime lastLoginAt,
        OffsetDateTime createdAt
) {}
