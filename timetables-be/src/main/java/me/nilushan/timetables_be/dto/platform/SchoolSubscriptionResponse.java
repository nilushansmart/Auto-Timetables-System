package me.nilushan.timetables_be.dto.platform;

import me.nilushan.timetables_be.model.enums.SubscriptionStatus;

import java.time.OffsetDateTime;

public record SchoolSubscriptionResponse(
        Long id,
        Long schoolId,
        Long planId,
        String planCode,
        String planName,
        SubscriptionStatus status,
        OffsetDateTime startsAt,
        OffsetDateTime expiresAt,
        Boolean autoRenew,
        boolean expired
) {}
