package me.nilushan.timetables_be.dto.substitution;

import java.time.OffsetDateTime;

public record NotificationResponse(
        Long id,
        Long schoolId,
        Long recipientUserId,
        Long recipientTeacherId,
        String type,
        String channel,
        String title,
        String message,
        String referenceEntity,
        Long referenceId,
        Boolean isRead,
        OffsetDateTime readAt,
        OffsetDateTime createdAt
) {}
