package me.nilushan.timetables_be.dto.auth;

import me.nilushan.timetables_be.model.enums.UserRole;

import java.time.OffsetDateTime;

public record SchoolUserResponse(
        Long id,
        Long schoolId,
        Long teacherId,
        String email,
        String fullName,
        UserRole role,
        Boolean active,
        String passwordSetupToken,
        OffsetDateTime tokenExpiresAt,
        OffsetDateTime createdAt
) {}
