package me.nilushan.timetables_be.dto.platform;

import java.time.OffsetDateTime;

public record AuditLogResponse(
        Long id,
        Long schoolId,
        Long userId,
        String action,
        String entity,
        Long entityId,
        String detail,
        OffsetDateTime createdAt
) {}
