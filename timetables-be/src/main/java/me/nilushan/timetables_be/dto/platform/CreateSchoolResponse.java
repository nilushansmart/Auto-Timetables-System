package me.nilushan.timetables_be.dto.platform;

import java.time.OffsetDateTime;

public record CreateSchoolResponse(
        PlatformSchoolResponse school,
        Long adminUserId,
        String adminEmail,
        String passwordSetupToken,
        String passwordSetupUrl,
        OffsetDateTime tokenExpiresAt,
        String templateCodeApplied,
        int timeSlotsCreated,
        int gradesCreated,
        int streamsCreated,
        int subjectsCreated,
        int constraintConfigsCreated,
        SchoolSubscriptionResponse subscription
) {}
