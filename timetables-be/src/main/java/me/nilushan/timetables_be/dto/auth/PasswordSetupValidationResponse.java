package me.nilushan.timetables_be.dto.auth;

import java.time.OffsetDateTime;

public record PasswordSetupValidationResponse(
        boolean valid,
        String email,
        String fullName,
        String schoolName,
        OffsetDateTime expiresAt
) {}
